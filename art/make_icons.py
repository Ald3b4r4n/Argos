"""Gera a identidade visual e todos os icones do Argos (Windows ICO/PNG + Android Adaptive Icon).

Uso: python art/make_icons.py
Saidas:
  art/argos-source.png, art/argos.png, art/argos.ico
  desktop/src/main/resources/argos.png
  android/src/main/res/mipmap-*/ic_launcher_bg.png
  android/src/main/res/drawable-nodpi/argos_logo.png
"""
import math
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")

ROOT = Path(__file__).resolve().parent.parent
ART = ROOT / "art"
RES = ROOT / "android" / "src" / "main" / "res"
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}


def lerp(a: int, b: int, t: float) -> int:
    return int(a + (b - a) * max(0.0, min(1.0, t)))


def create_argos_master(size: int = 1024) -> Image.Image:
    # Render em alta resolucao (supersampling 2x = 2048) para bordas impecaveis
    s = size * 2
    cx, cy = s / 2.0, s / 2.0
    bg = Image.new("RGBA", (s, s), (10, 14, 28, 255))
    px = bg.load()

    # Fundo degradê estúdio: midnight slate -> deep indigo -> toque ciano sutil no centro
    for y in range(s):
        fy = y / (s - 1)
        for x in range(s):
            fx = x / (s - 1)
            dx = (x - cx) / (s * 0.55)
            dy = (y - cy) / (s * 0.55)
            dist = math.hypot(dx, dy)
            glow = max(0.0, 1.0 - dist) ** 2.2
            diag = 0.5 * fx + 0.5 * fy
            r = lerp(11, 22, diag) + int(16 * glow)
            g = lerp(16, 26, diag) + int(36 * glow)
            b = lerp(34, 62, diag) + int(68 * glow)
            px[x, y] = (min(255, r), min(255, g), min(255, b), 255)

    # Halo suave cyan/violeta atrás do olho-lente
    halo = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    hd = ImageDraw.Draw(halo)
    hd.ellipse((cx - s * 0.34, cy - s * 0.24, cx + s * 0.34, cy + s * 0.24), fill=(0, 212, 255, 70))
    hd.ellipse((cx - s * 0.22, cy - s * 0.22, cx + s * 0.22, cy + s * 0.22), fill=(124, 92, 255, 95))
    halo = halo.filter(ImageFilter.GaussianBlur(radius=s * 0.08))
    bg = Image.alpha_composite(bg, halo)

    # Camada vetorial principal
    fg = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    draw = ImageDraw.Draw(fg)

    # Cantoneiras de visor de câmera (viewfinder) nos 4 cantos internos
    margin = s * 0.145
    arm = s * 0.115
    thick = max(8, int(s * 0.022))
    vf_color = (140, 225, 255, 190)
    # Top-left
    draw.rounded_rectangle((margin, margin, margin + arm, margin + thick), radius=thick // 2, fill=vf_color)
    draw.rounded_rectangle((margin, margin, margin + thick, margin + arm), radius=thick // 2, fill=vf_color)
    # Top-right
    draw.rounded_rectangle((s - margin - arm, margin, s - margin, margin + thick), radius=thick // 2, fill=vf_color)
    draw.rounded_rectangle((s - margin - thick, margin, s - margin, margin + arm), radius=thick // 2, fill=vf_color)
    # Bottom-left
    draw.rounded_rectangle((margin, s - margin - thick, margin + arm, s - margin), radius=thick // 2, fill=vf_color)
    draw.rounded_rectangle((margin, s - margin - arm, margin + thick, s - margin), radius=thick // 2, fill=vf_color)
    # Bottom-right
    draw.rounded_rectangle((s - margin - arm, s - margin - thick, s - margin, s - margin), radius=thick // 2, fill=vf_color)
    draw.rounded_rectangle((s - margin - thick, s - margin - arm, s - margin, s - margin), radius=thick // 2, fill=vf_color)

    # Contorno do Olho de Argos (amêndoa geométrica com gradiente cyan -> violeta)
    eye_mask = Image.new("L", (s, s), 0)
    em = ImageDraw.Draw(eye_mask)
    pts_top = []
    pts_bot = []
    steps = 120
    rx = s * 0.365
    ry = s * 0.225
    for i in range(steps + 1):
        t = (i / steps) * 2.0 - 1.0  # -1..1
        x = cx + t * rx
        arch = (1.0 - t * t) ** 0.82
        pts_top.append((x, cy - arch * ry))
        pts_bot.append((x, cy + arch * ry))
    eye_poly = pts_top + list(reversed(pts_bot))
    em.polygon(eye_poly, fill=255)

    # Máscara interna para criar anel grosso do olho
    inner_mask = Image.new("L", (s, s), 0)
    im = ImageDraw.Draw(inner_mask)
    rx_i = s * 0.305
    ry_i = s * 0.168
    pts_ti, pts_bi = [], []
    for i in range(steps + 1):
        t = (i / steps) * 2.0 - 1.0
        x = cx + t * rx_i
        arch = (1.0 - t * t) ** 0.85
        pts_ti.append((x, cy - arch * ry_i))
        pts_bi.append((x, cy + arch * ry_i))
    im.polygon(pts_ti + list(reversed(pts_bi)), fill=255)

    # Preenchimento translúcido escuro dentro do olho
    eye_interior = Image.new("RGBA", (s, s), (12, 20, 42, 215))
    bg.paste(eye_interior, (0, 0), inner_mask)

    # Anel externo do olho em gradiente cyan elétrico -> índigo violeta
    ring_grad = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    rg = ring_grad.load()
    for y in range(int(cy - ry - 4), int(cy + ry + 4)):
        for x in range(int(cx - rx - 4), int(cx + rx + 4)):
            if eye_mask.getpixel((x, y)) > 0 and inner_mask.getpixel((x, y)) == 0:
                t = (x - (cx - rx)) / (2 * rx)
                r = lerp(0, 148, t)
                g = lerp(224, 96, t)
                b = lerp(255, 255, t)
                rg[x, y] = (r, g, b, 255)
    bg = Image.alpha_composite(bg, ring_grad)

    # Íris / lente circular com anel brilhante
    iris_r = s * 0.158
    iris_layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    idraw = ImageDraw.Draw(iris_layer)
    idraw.ellipse((cx - iris_r, cy - iris_r, cx + iris_r, cy + iris_r), fill=(18, 30, 62, 255), outline=(0, 218, 255, 255), width=int(s * 0.024))
    # Segundo anel sutil de lente
    r2 = s * 0.118
    idraw.ellipse((cx - r2, cy - r2, cx + r2, cy + r2), outline=(139, 92, 246, 220), width=int(s * 0.010))

    # Pupila REC (coral vibrante com brilho)
    rec_glow = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    rgd = ImageDraw.Draw(rec_glow)
    pr_g = s * 0.095
    rgd.ellipse((cx - pr_g, cy - pr_g, cx + pr_g, cy + pr_g), fill=(255, 59, 92, 145))
    rec_glow = rec_glow.filter(ImageFilter.GaussianBlur(radius=s * 0.032))
    bg = Image.alpha_composite(bg, iris_layer)
    bg = Image.alpha_composite(bg, rec_glow)

    pupil_layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pupil_layer)
    pr = s * 0.068
    pd.ellipse((cx - pr, cy - pr, cx + pr, cy + pr), fill=(255, 59, 92, 255))
    # Reflexo especular de lente
    sr = s * 0.022
    pd.ellipse((cx - pr * 0.58 - sr, cy - pr * 0.55 - sr, cx - pr * 0.58 + sr, cy - pr * 0.55 + sr), fill=(255, 255, 255, 235))
    sr2 = s * 0.011
    pd.ellipse((cx + pr * 0.42 - sr2, cy + pr * 0.42 - sr2, cx + pr * 0.42 + sr2, cy + pr * 0.42 + sr2), fill=(255, 210, 220, 170))

    bg = Image.alpha_composite(bg, fg)
    bg = Image.alpha_composite(bg, pupil_layer)
    return bg.resize((size, size), Image.LANCZOS)


def rounded(img: Image.Image, radius_ratio: float) -> Image.Image:
    size = img.size[0]
    mask = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, size * 4 - 1, size * 4 - 1),
        radius=int(size * 4 * radius_ratio),
        fill=255,
    )
    mask = mask.resize((size, size), Image.LANCZOS)
    out = img.copy()
    out.putalpha(mask)
    return out


def main() -> None:
    ART.mkdir(parents=True, exist_ok=True)
    src = create_argos_master(1024)
    src.save(ART / "argos-source.png")

    # Desktop: cantos arredondados
    desk = rounded(src, 0.22)
    desk.resize((512, 512), Image.LANCZOS).save(ART / "argos.png")
    res_dir = ROOT / "desktop" / "src" / "main" / "resources"
    res_dir.mkdir(parents=True, exist_ok=True)
    desk.resize((256, 256), Image.LANCZOS).save(res_dir / "argos.png")
    desk.save(ART / "argos.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    # Android Adaptive Icon (108dp com zona segura de 72dp)
    big = src.resize((1024, 1024), Image.LANCZOS).filter(ImageFilter.GaussianBlur(50))
    inner = src.resize((740, 740), Image.LANCZOS)
    big.paste(inner, ((1024 - 740) // 2, (1024 - 740) // 2))
    for name, scale in DENSITIES.items():
        d = RES / f"mipmap-{name}"
        d.mkdir(parents=True, exist_ok=True)
        big.resize((round(108 * scale), round(108 * scale)), Image.LANCZOS).save(d / "ic_launcher_bg.png")

    # Android logo arredondado
    logo_dir = RES / "drawable-nodpi"
    logo_dir.mkdir(parents=True, exist_ok=True)
    desk.resize((192, 192), Image.LANCZOS).save(logo_dir / "argos_logo.png")
    print("Icones do Argos gerados com sucesso!")


if __name__ == "__main__":
    main()
