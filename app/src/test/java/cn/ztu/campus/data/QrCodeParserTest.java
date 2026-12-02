package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/**
 * 热水设备二维码/蓝牙设备码解析。
 *
 * <p>格式来自趣智校园客户端：二维码首字段 {@code KLCXKJ-Water}，
 * 末字段是 12 位十六进制设备码；蓝牙广播用 MAC 当设备码。</p>
 */
public class QrCodeParserTest {

    @Test
    public void parseQrWithThreeFields() {
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.parseSnCode("KLCXKJ-Water,25140901,A1B2C3D4E5F6"));
    }

    @Test
    public void parseQrWithCommaInMiddleField() {
        // 中间字段本身可能含逗号，必须取最后一个可归一化的字段
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.parseSnCode("KLCXKJ-Water,3栋,2层,A1B2C3D4E5F6"));
    }

    @Test
    public void parseQrIsCaseInsensitiveOnPrefix() {
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.parseSnCode("klcxkj-water,x,A1B2C3D4E5F6"));
    }

    @Test
    public void parseQrStripsLeadingBom() {
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.parseSnCode("\uFEFFKLCXKJ-Water,x,A1B2C3D4E5F6"));
    }

    @Test
    public void parseRejectsForeignQr() {
        // 别的系统二维码，不该被当成热水设备
        assertNull(QrCodeParser.parseSnCode("https://example.com/abc"));
        assertNull(QrCodeParser.parseSnCode("WIFI:S:abc;P:123;;"));
    }

    @Test
    public void parseRejectsTooFewFields() {
        assertNull(QrCodeParser.parseSnCode("KLCXKJ-Water,A1B2C3D4E5F6"));
    }

    @Test
    public void parseRejectsBadCode() {
        // 长度不对、含非十六进制字符
        assertNull(QrCodeParser.parseSnCode("KLCXKJ-Water,x,ZZZZZZZZZZZZ"));
        assertNull(QrCodeParser.parseSnCode("KLCXKJ-Water,x,A1B2C3"));
    }

    @Test
    public void plainCodeIsAccepted() {
        // 用户直接粘设备码也认
        assertEquals("A1B2C3D4E5F6", QrCodeParser.parseSnCode("A1B2C3D4E5F6"));
        assertEquals("A1B2C3D4E5F6", QrCodeParser.parseSnCode("a1b2c3d4e5f6"));
    }

    @Test
    public void normalizeHandlesColonAndLowercase() {
        assertEquals("A1B2C3D4E5F6", QrCodeParser.normalizeSnCode("a1:b2:c3:d4:e5:f6"));
        assertEquals("A1B2C3D4E5F6", QrCodeParser.normalizeSnCode("A1-B2-C3-D4-E5-F6"));
        assertEquals("A1B2C3D4E5F6", QrCodeParser.normalizeSnCode("  A1B2C3D4E5F6  "));
    }

    @Test
    public void normalizeRejectsWrongLength() {
        assertNull(QrCodeParser.normalizeSnCode("A1B2C3"));
        assertNull(QrCodeParser.normalizeSnCode("A1B2C3D4E5F6A7"));
        assertNull(QrCodeParser.normalizeSnCode(""));
        assertNull(QrCodeParser.normalizeSnCode(null));
    }

    @Test
    public void bleUsesMacAsCode() {
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.fromBleDevice("KLCXKJ-Water", "A1:B2:C3:D4:E5:F6"));
        assertEquals("A1B2C3D4E5F6",
                QrCodeParser.fromBleDevice("KLCXKJ-Water-01", "A1:B2:C3:D4:E5:F6"));
    }

    @Test
    public void bleRejectsOtherDevices() {
        assertNull(QrCodeParser.fromBleDevice("Mi Band 7", "A1:B2:C3:D4:E5:F6"));
        assertNull(QrCodeParser.fromBleDevice(null, "A1:B2:C3:D4:E5:F6"));
        assertNull(QrCodeParser.fromBleDevice("KLCXKJ-Water", null));
    }

    @Test
    public void displayFormatGroupsByByte() {
        assertEquals("A1:B2:C3:D4:E5:F6", QrCodeParser.formatForDisplay("a1b2c3d4e5f6"));
    }
}
