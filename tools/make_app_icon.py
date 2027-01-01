#!/usr/bin/env python3
"""앱 아이콘을 게임의 로고에서 만든다. (필요한 것: pip install pillow)

    python tools/make_app_icon.py [shanghai 폴더]      # 기본은 sync_html.sh 가 받아 둔 .shanghai/

로고(asset/img/logo.webp)의 아래쪽에 있는 여권 두 권과 마작패 세 개만 떼어 쓴다. 제목 글자는 아이콘 크기에서
읽히지 않으므로 뺀다. 새로 그리는 것은 바탕(게임의 웹 아이콘과 같은 하늘빛)과 그림자뿐이다.

  app/src/main/res/mipmap-xxxhdpi/ic_launcher_{background,foreground}.png   적응형 아이콘의 두 겹 (432px = 108dp × 4)
  store/play_icon_512.png                                                  플레이 콘솔에 올릴 512×512. 둥글게 오리는 일은 플레이가 한다
"""
import pathlib
import sys

from PIL import Image, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res/mipmap-xxxhdpi"
CROP = (226, 322, 692, 650)                        # 로고(920×662)에서 여권과 패가 있는 자리
TOP, BOTTOM = (158, 222, 246), (84, 172, 222)      # 바탕의 위와 아래
SHADOW = (8, 40, 78)


def emblem(game: pathlib.Path) -> Image.Image:
    logo = Image.open(game / "asset/img/logo.webp").convert("RGBA")
    if logo.size != (920, 662):
        sys.exit(f"로고의 크기가 바뀌었습니다: {logo.size}. CROP 을 다시 맞추세요.")
    im = logo.crop(CROP)
    return im.crop(im.getchannel("A").point(lambda v: 255 if v > 24 else 0).getbbox())


def background(n: int) -> Image.Image:
    column = Image.new("RGB", (1, n))
    for y in range(n):
        t = y / (n - 1)
        column.putpixel((0, y), tuple(round(a + (b - a) * t) for a, b in zip(TOP, BOTTOM)))
    return column.resize((n, n))


def foreground(art: Image.Image, n: int, width: float) -> Image.Image:
    """n×n 투명 바탕의 가운데에 그림을 폭 width(비율)로 놓고 그림자를 깐다."""
    w = round(n * width)
    small = art.resize((w, round(w * art.height / art.width)), Image.LANCZOS)
    at = ((n - small.width) // 2, (n - small.height) // 2)
    layer = Image.new("RGBA", (n, n), (*SHADOW, 0))
    alpha = Image.new("L", (n, n))
    alpha.paste(small.getchannel("A").point(lambda v: round(v * 0.45)), (at[0], at[1] + round(n * 0.014)))
    layer.putalpha(alpha.filter(ImageFilter.GaussianBlur(n * 0.01)))
    layer.alpha_composite(small, at)
    return layer


def main() -> None:
    game = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / ".shanghai"
    art = emblem(game)
    RES.mkdir(parents=True, exist_ok=True)
    (ROOT / "store").mkdir(exist_ok=True)
    # 적응형 아이콘은 가운데 66/108 의 원 안만 반드시 보인다. 네 귀퉁이가 빈 그림이라 폭을 그보다 조금 작게 잡는다.
    background(432).save(RES / "ic_launcher_background.png", optimize=True)
    foreground(art, 432, 0.56).save(RES / "ic_launcher_foreground.png", optimize=True)
    play = background(512).convert("RGBA")
    play.alpha_composite(foreground(art, 512, 0.84))
    play.save(ROOT / "store/play_icon_512.png", optimize=True)


main()
