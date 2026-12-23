# 用选定的前景图（透明底「昭」字）生成全部 mipmap 资源：
#   - ic_launcher_foreground.webp（自适应图标前景，108dp 系列）
#   - ic_launcher.webp（旧版整图标，深青底 + 居中主体）
#   - ic_launcher_round.webp（圆形版）
# 用法：python tools\icon-gen.py <前景PNG路径>
import os
import sys

from PIL import Image

BG = (21, 107, 120, 255)  # #156B78

# 密度 → (旧版图标边长, 前景画布边长)
DENSITIES = {
    "mdpi": (48, 108),
    "hdpi": (72, 162),
    "xhdpi": (96, 216),
    "xxhdpi": (144, 324),
    "xxxhdpi": (192, 432),
}


def main():
    src_path = sys.argv[1]
    res = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                       "app", "src", "main", "res")
    src = Image.open(src_path).convert("RGBA")

    for density, (legacy, fg_canvas) in DENSITIES.items():
        out_dir = os.path.join(res, "mipmap-" + density)

        # 自适应图标前景：整图就是 108dp 画布，主体已在安全区内，直接缩放。
        fg = src.resize((fg_canvas, fg_canvas), Image.LANCZOS)
        fg.save(os.path.join(out_dir, "ic_launcher_foreground.webp"), "WEBP",
                quality=95, method=6)

        # 旧版方形图标：深青底 + 主体缩到画布 62%。
        square = Image.new("RGBA", (legacy, legacy), BG)
        glyph_size = int(round(legacy * 0.62))
        bbox = src.getbbox()
        glyph = src.crop(bbox).resize((glyph_size, glyph_size), Image.LANCZOS)
        offset = (legacy - glyph_size) // 2
        square.alpha_composite(glyph, (offset, offset))
        square.convert("RGB").save(
            os.path.join(out_dir, "ic_launcher.webp"), "WEBP", quality=95, method=6)

        # 圆形图标：深青整圆 + 主体。
        circle_mask = Image.new("L", (legacy, legacy), 0)
        from PIL import ImageDraw
        draw = ImageDraw.Draw(circle_mask)
        draw.ellipse((0, 0, legacy, legacy), fill=255)
        round_icon = Image.new("RGBA", (legacy, legacy), (0, 0, 0, 0))
        round_icon.paste(square, (0, 0), circle_mask)
        round_icon.save(os.path.join(out_dir, "ic_launcher_round.webp"), "WEBP",
                        quality=95, method=6)
        print("done", density)


if __name__ == "__main__":
    main()
