#!/usr/bin/env python3
"""스토어의 그래픽 이미지를 이미 있는 그림에서 굽는다. (필요한 것: pip install pillow)

    python tools/make_store_art.py [gamemaker 저장소]      기본값: ../../github5/gamemaker, 없으면 ../gamemaker

store/feature_graphic_1024x500.png   세계지도 위의 로고(gamemaker 의 travel_logo.webp)를 1024×500 으로 오린 것. 알파 없음

새로 그린 그림은 없다. 앱 아이콘(store/play_icon_512.png)은 tools/make_app_icon.py 가 굽는다.
"""
import pathlib
import sys

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
ART = "gamemaker/core/packs/travel_mahjong_art_baked/travel_logo.webp"
SIZE, TOP = (1024, 500), 76                         # TOP: 원화(1344×756)에서 오려 낼 윗줄. 제목부터 패의 아래까지 들어간다


def main() -> None:
    given = [pathlib.Path(sys.argv[1])] if len(sys.argv) > 1 else [ROOT.parent.parent / "github5/gamemaker", ROOT.parent / "gamemaker"]
    maker = next((p for p in given if (p / ART).is_file()), None)
    if maker is None:
        sys.exit(f"gamemaker 를 찾지 못했습니다: {', '.join(map(str, given))}")
    with Image.open(maker / ART) as im:
        high = round(im.width * SIZE[1] / SIZE[0])
        out = im.convert("RGB").crop((0, TOP, im.width, TOP + high)).resize(SIZE, Image.LANCZOS)
    (ROOT / "store").mkdir(exist_ok=True)
    out.save(ROOT / "store/feature_graphic_1024x500.png", optimize=True)


main()
