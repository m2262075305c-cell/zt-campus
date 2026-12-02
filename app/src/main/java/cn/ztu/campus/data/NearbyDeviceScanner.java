package cn.ztu.campus.data;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 附近热水设备发现（BLE）。
 *
 * <p>热水器的蓝牙广播名固定是 {@code KLCXKJ-Water}，MAC 地址就是设备码。
 * 这样用户不用找二维码，站在设备旁边就能直接绑定。</p>
 *
 * <p><b>发现不等于可信</b>：蓝牙广播任何人都能伪造，所以扫到的 MAC 只是「候选」，
 * 必须再调 {@code /device/info/mac} 由服务端确认这台设备属于当前账号，才能绑定。
 * 这个判据写在 {@link #fromBle} 的注释里，实现见 HotWaterActivity.bindByCode。</p>
 *
 * <p>没有蓝牙、没授权、蓝牙关闭，都通过 {@link Callback#onError} 如实报出，
 * 由 UI 引导用户改用扫码或手输，不假装扫描成功。</p>
 */
public final class NearbyDeviceScanner {
    /** 扫描时长：8 秒。再长用户会以为卡住。 */
    private static final long SCAN_TIMEOUT_MS = 8000L;

    /** 扫描回调。全部在主线程。 */
    public interface Callback {
        /** 发现一台候选设备。已去重。 */
        void onFound(Device device);
        /** 扫描正常结束（超时，未发现不等于出错）。 */
        void onFinished();
        /** 无法扫描，附带可直接展示给用户的原因。 */
        void onError(String message);
    }

    /** 一台候选设备。 */
    public static final class Device {
        public final String snCode;
        public final String name;
        public final int rssi;

        Device(String snCode, String name, int rssi) {
            this.snCode = snCode;
            this.name = name;
            this.rssi = rssi;
        }

        /** 展示用名字：设备自报名字为空时给个通用名。 */
        public String displayName() {
            return name == null || name.trim().isEmpty() ? "校园热水器" : name.trim();
        }
    }

    private final Context context;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Device> seen = new LinkedHashMap<>();
    private ScanCallback scanCallback;
    private BluetoothLeScanner scanner;
    private Runnable timeout;
    private boolean running;

    public NearbyDeviceScanner(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
    }

    /** 权限是否齐（Android 12+ 要 BLUETOOTH_SCAN，之前要位置权限）。 */
    public static boolean hasPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** 需要申请的权限列表。 */
    public static String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    /** 开始扫描。重复调用会先停掉上一轮。 */
    @SuppressLint("MissingPermission")
    public void start() {
        stop();
        seen.clear();
        try {
            BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null) { fail("这台设备不支持蓝牙，请用扫码或手动输入设备码"); return; }
            if (!adapter.isEnabled()) { fail("请先打开蓝牙后重试，或用扫码绑定"); return; }
            if (!hasPermission(context)) { fail("需要「附近的设备」权限才能搜索，请授权后重试"); return; }

            BluetoothLeScanner ble = adapter.getBluetoothLeScanner();
            if (ble == null) { fail("蓝牙扫描暂不可用，请重试或用扫码绑定"); return; }
            scanner = ble;
            running = true;

            final ScanCallback cb = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult result) {
                    handler.post(() -> handleResult(result));
                }
                @Override public void onScanFailed(int errorCode) {
                    handler.post(() -> {
                        stop();
                        fail("扫描失败（" + errorCode + "），请稍后重试或用扫码绑定");
                    });
                }
            };
            scanCallback = cb;
            ble.startScan(null,
                    new ScanSettings.Builder()
                            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                            .build(), cb);

            timeout = () -> { stop(); callback.onFinished(); };
            handler.postDelayed(timeout, SCAN_TIMEOUT_MS);
        } catch (SecurityException exc) {
            fail("蓝牙权限被拒绝，请授权后重试");
        } catch (IllegalStateException exc) {
            fail("蓝牙状态发生变化，请重新打开蓝牙");
        }
    }

    private void handleResult(ScanResult result) {
        if (!running) return;
        try {
            String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
            if (name == null) name = result.getDevice().getName();
            String sn = QrCodeParser.fromBleDevice(name, result.getDevice().getAddress());
            if (sn == null) return;
            if (seen.containsKey(sn)) return;
            Device device = new Device(sn, name, result.getRssi());
            seen.put(sn, device);
            callback.onFound(device);
        } catch (SecurityException ignored) {
            // 权限在半途被撤，下一轮 stop 会处理
        }
    }

    /** 停止扫描（页面退出、用户取消、超时都会调）。 */
    @SuppressLint("MissingPermission")
    public void stop() {
        running = false;
        if (timeout != null) { handler.removeCallbacks(timeout); timeout = null; }
        ScanCallback cb = scanCallback;
        scanCallback = null;
        if (cb != null && scanner != null) {
            try { scanner.stopScan(cb); } catch (Exception ignored) { }
        }
        scanner = null;
    }

    private void fail(String message) {
        stop();
        callback.onError(message);
    }
}
