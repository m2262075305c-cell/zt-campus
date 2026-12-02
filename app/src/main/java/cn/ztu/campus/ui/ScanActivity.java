package cn.ztu.campus.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.ztu.campus.data.QrCodeParser;

/**
 * 扫一扫：扫热水设备上的二维码，解析出 12 位设备码后回传。
 *
 * <p>用 Camera2 + ImageReader 自己取帧、zxing 解码，<b>不引入 androidx.camera</b>：
 * 后者会带进一大串依赖，而这里只需要「拿到 YUV 帧 → 解一次码」。</p>
 *
 * <p>只认 {@link QrCodeParser#parseSnCode} 认可的码；扫到别的二维码不退出，
 * 继续扫，并提示「不是热水设备码」。这样用户扫错了不用重开相机。</p>
 *
 * <p>结果通过 {@link #EXTRA_SN_CODE} 回传，调用方接 {@code onActivityResult}。</p>
 */
public class ScanActivity extends Activity {
    public static final String EXTRA_SN_CODE = "sn_code";

    private static final String TAG = "ZTC-Scan";
    private static final int REQ_CAMERA = 2001;

    /** 解码用的取帧尺寸：太小解不出，太慢。1280x720 在千元机上也够快。 */
    private static final int TARGET_WIDTH = 1280;
    private static final int TARGET_HEIGHT = 720;
    /** 解码节流：两帧之间至少间隔这么多毫秒，避免把 CPU 打满。 */
    private static final long DECODE_INTERVAL_MS = 260;

    private FrameLayout root;
    private SurfaceView preview;
    private TextView hint;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private HandlerThread background;
    private Handler backgroundHandler;
    private final AtomicBoolean decoding = new AtomicBoolean(false);
    private long lastDecodeAt = 0L;
    private boolean found = false;
    private final MultiFormatReader reader2 = new MultiFormatReader();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        } else {
            startCamera();
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        // 预览层：相机画面必须输出到这里，否则屏幕只会是黑的（只有 ImageReader 拿不到可见画面）。
        preview = new SurfaceView(this);
        root.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout layer = new LinearLayout(this);
        layer.setOrientation(LinearLayout.VERTICAL);
        layer.setGravity(Gravity.CENTER);
        layer.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));

        TextView title = Ui.bold(this, "扫描热水设备二维码", 18, 0xFFFFFFFF);
        title.setGravity(Gravity.CENTER);
        layer.addView(title);

        hint = Ui.text(this, "把设备上的二维码放进取景框", 13, 0xFFCCCCCC);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        layer.addView(hint);

        TextView manual = Ui.outlineButton(this, "手动输入设备码");
        manual.setOnClickListener(v -> finishWithManual());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 22);
        layer.addView(manual, lp);

        root.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 提示层要能点到底下的相机预览，但按钮自己消费点击
        setContentView(root);
    }

    private void finishWithManual() {
        // 交给调用方弹手动输入框：这里只回一个空结果表示「用户选择手输」
        setResult(RESULT_CANCELED);
        finish();
    }

    /* ---------------- 相机 ---------------- */

    private void startCamera() {
        background = new HandlerThread("zt-scan");
        background.start();
        backgroundHandler = new Handler(background.getLooper());
        try {
            CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            if (manager == null) { fail("相机不可用，请手动输入设备码"); return; }
            String cameraId = null;
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics ch = manager.getCameraCharacteristics(id);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    break;
                }
            }
            if (cameraId == null) { fail("没有找到后置相机，请手动输入设备码"); return; }

            CameraCharacteristics ch = manager.getCameraCharacteristics(cameraId);
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) { fail("相机参数不可用，请手动输入设备码"); return; }

            Size size = chooseSize(map.getOutputSizes(ImageFormat.YUV_420_888));
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                    ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::onFrame, backgroundHandler);

            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    camera = device;
                    createSession();
                }
                @Override public void onDisconnected(CameraDevice device) {
                    device.close();
                    camera = null;
                }
                @Override public void onError(CameraDevice device, int error) {
                    device.close();
                    camera = null;
                    runOnUiThread(() -> fail("相机打开失败（" + error + "），请手动输入设备码"));
                }
            }, backgroundHandler);
        } catch (CameraAccessException | SecurityException exc) {
            fail("无法使用相机：" + exc.getMessage());
        }
    }

    /** 选一个接近目标尺寸的档位；优先宽高比 16:9。 */
    private Size chooseSize(Size[] sizes) {
        if (sizes == null || sizes.length == 0) return new Size(TARGET_WIDTH, TARGET_HEIGHT);
        Size best = sizes[0];
        long bestScore = Long.MAX_VALUE;
        for (Size s : sizes) {
            long area = (long) s.getWidth() * s.getHeight();
            long target = (long) TARGET_WIDTH * TARGET_HEIGHT;
            long score = Math.abs(area - target);
            if (score < bestScore) { bestScore = score; best = s; }
        }
        return best;
    }

    /**
     * 建立相机会话。
     *
     * <p>必须等 {@link SurfaceView} 的 Surface 真正就绪（{@code surfaceCreated}）才能建会话，
     * 否则会抛 {@code IllegalArgumentException}；而且两个输出都要加进去：
     * 只加 ImageReader 时用户看到的是黑屏。</p>
     */
    private void createSession() {
        if (camera == null || reader == null) return;
        SurfaceHolder holder = preview.getHolder();
        Surface previewSurface = holder.getSurface();
        if (previewSurface == null || !previewSurface.isValid()) {
            // 还没就绪，等 surfaceCreated 回调再试
            holder.addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder h) { createSession(); }
                @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) { }
                @Override public void surfaceDestroyed(SurfaceHolder h) { }
            });
            return;
        }
        try {
            CaptureRequest.Builder builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(previewSurface);
            builder.addTarget(reader.getSurface());
            builder.set(CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(Arrays.asList(previewSurface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession s) {
                            session = s;
                            try {
                                s.setRepeatingRequest(builder.build(), null, backgroundHandler);
                            } catch (CameraAccessException exc) {
                                Log.w(TAG, "预览请求失败：" + exc.getMessage());
                            }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession s) {
                            runOnUiThread(() -> fail("相机会话建立失败，请手动输入设备码"));
                        }
                    }, backgroundHandler);
        } catch (CameraAccessException | IllegalArgumentException exc) {
            fail("相机会话失败：" + exc.getMessage());
        }
    }

    /* ---------------- 解码 ---------------- */

    private void onFrame(ImageReader imageReader) {
        Image image = null;
        try {
            image = imageReader.acquireLatestImage();
            if (image == null || found) return;
            long now = System.currentTimeMillis();
            if (now - lastDecodeAt < DECODE_INTERVAL_MS) return;
            if (!decoding.compareAndSet(false, true)) return;
            lastDecodeAt = now;

            byte[] y = toByteArray(image);
            int width = image.getWidth();
            int height = image.getHeight();
            String text = decode(y, width, height);
            if (text != null) {
                String sn = QrCodeParser.parseSnCode(text);
                if (sn != null) {
                    found = true;
                    runOnUiThread(() -> finishWithCode(sn));
                } else {
                    runOnUiThread(() -> hint.setText("这不是热水设备码，请对准设备上的二维码"));
                }
            }
        } catch (Exception exc) {
            Log.w(TAG, "解码异常：" + exc.getMessage());
        } finally {
            if (image != null) image.close();
            decoding.set(false);
        }
    }

    /** YUV_420_888 只取 Y 平面（灰度足够解码二维码）。 */
    private byte[] toByteArray(Image image) {
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        byte[] data = new byte[buffer.remaining()];
        buffer.get(data);
        return data;
    }

    private String decode(byte[] y, int width, int height) {
        try {
            LuminanceSource source = new PlanarYUVLuminanceSource(
                    y, width, height, 0, 0, width, height, false);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Result result = reader2.decodeWithState(bitmap);
            return result == null ? null : result.getText();
        } catch (NotFoundException ignored) {
            return null;
        } catch (Exception exc) {
            Log.w(TAG, "zxing： " + exc.getMessage());
            return null;
        } finally {
            reader2.reset();
        }
    }

    private void finishWithCode(String sn) {
        Toast.makeText(this, "已识别设备码", Toast.LENGTH_SHORT).show();
        Intent data = new Intent();
        data.putExtra(EXTRA_SN_CODE, sn);
        setResult(RESULT_OK, data);
        finish();
    }

    private void fail(String message) {
        if (isFinishing()) return;
        hint.setText(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    /* ---------------- 生命周期 ---------------- */

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_CAMERA) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else {
                fail("没有相机权限，请手动输入设备码");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        releaseCamera();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        releaseCamera();
        if (background != null) {
            background.quitSafely();
            background = null;
        }
    }

    private void releaseCamera() {
        try {
            if (session != null) { session.close(); session = null; }
            if (camera != null) { camera.close(); camera = null; }
            if (reader != null) { reader.close(); reader = null; }
        } catch (Exception ignored) { }
    }
}
