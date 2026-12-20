#!/usr/bin/env python3
import argparse
from pathlib import Path

from PIL import Image, ImageDraw

REPO = Path(__file__).resolve().parents[1]
MONOCHROME = '''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <group android:scaleX="0.66" android:scaleY="0.66" android:translateX="21" android:translateY="21">
        <path android:fillColor="#FFFFFFFF"
            android:pathData="M14,67 L24,35 C28,25 34,23 41,27 C46,30 50,36 55,43 L67,62 C70,67 75,71 78,66 L80,36 L61,47 C59,48 58,45 59,42 L63,33 C65,29 67,29 72,29 L79,29 C84,29 84,33 83,38 L82,62 C82,71 79,75 74,75 C65,75 61,69 56,62 L39,40 C36,35 33,33 29,33 L24,58 Z" />
        <path android:fillColor="#00000000" android:strokeColor="#FFFFFFFF"
            android:strokeWidth="2.4" android:strokeLineCap="round" android:strokeLineJoin="round"
            android:pathData="M68,44 L65,47 L68,50 M77,44 L80,47 L77,50 M74,42 L71,52" />
        <path android:fillColor="#00000000" android:strokeColor="#FFFFFFFF"
            android:strokeWidth="2.6" android:strokeLineCap="round"
            android:pathData="M47,26 C73,15 95,16 95,30 C95,48 67,67 37,75 C9,83 -5,72 7,55" />
        <path android:fillColor="#FFFFFFFF"
            android:pathData="M80,9 C80,18 78,20 70,21 C78,21 80,23 80,31 C80,23 82,21 89,21 C82,20 80,18 80,9 Z" />
    </group>
</vector>
'''


def prepare_artwork(source):
    image = Image.open(source).convert('RGB')
    if image.width != image.height:
        raise ValueError('Launcher artwork must be square')
    width, height = image.size
    drawing = ImageDraw.Draw(image)
    for y in (*range(height // 4), *range(height * 3 // 4, height)):
        for direction in (1, -1):
            edge = 0 if direction == 1 else width - 1
            if min(image.getpixel((edge, y))) < 220:
                continue
            for offset in range(width // 4):
                x = edge + direction * offset
                red, green, blue = image.getpixel((x, y))
                if red + green + blue < 110 or (min(red, green, blue) < 100 and blue - max(red, green) > 30):
                    sample_x = min(width - 1, max(0, x + direction * 4))
                    drawing.line((edge, y, sample_x, y), fill=image.getpixel((sample_x, y)))
                    break
    return image


def adaptive_background(image):
    canvas_size = 432
    artwork_size = 264
    inset = (canvas_size - artwork_size) // 2
    artwork = image.resize((artwork_size, artwork_size), Image.Resampling.LANCZOS)
    canvas = Image.new('RGB', (canvas_size, canvas_size))
    for x in range(3):
        for y in range(3):
            source_x = (0, 0, artwork_size - 1)[x]
            source_y = (0, 0, artwork_size - 1)[y]
            source_width = (1, artwork_size, 1)[x]
            source_height = (1, artwork_size, 1)[y]
            target_x = (0, inset, inset + artwork_size)[x]
            target_y = (0, inset, inset + artwork_size)[y]
            target_width = (inset, artwork_size, inset)[x]
            target_height = (inset, artwork_size, inset)[y]
            tile = artwork.crop((source_x, source_y, source_x + source_width, source_y + source_height))
            canvas.paste(tile.resize((target_width, target_height), Image.Resampling.BICUBIC), (target_x, target_y))
    return canvas


def main():
    parser = argparse.ArgumentParser(description='Generate NovaCode launcher bitmaps from the supplied artwork')
    parser.add_argument('--source', type=Path, default=REPO / 'apps/android/artwork/novacode-icon.png')
    args = parser.parse_args()
    artwork = prepare_artwork(args.source)
    resources = REPO / 'apps/android/app/src/main/res'
    for density, size in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
        target = resources / ('mipmap-' + density) / 'novacode_launcher.png'
        target.parent.mkdir(parents=True, exist_ok=True)
        artwork.resize((size, size), Image.Resampling.LANCZOS).save(target, optimize=True)
    background = adaptive_background(artwork)
    target = resources / 'drawable-nodpi/novacode_launcher_artwork.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    background.save(target, optimize=True)
    (resources / 'drawable/novacode_launcher_background.xml').write_text('''<?xml version="1.0" encoding="utf-8"?>
<bitmap xmlns:android="http://schemas.android.com/apk/res/android"
    android:src="@drawable/novacode_launcher_artwork"
    android:gravity="fill"
    android:filter="true" />
''', encoding='utf-8')
    (resources / 'drawable/novacode_launcher_foreground.xml').write_text('''<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#00000000" />
</shape>
''', encoding='utf-8')
    (resources / 'drawable/novacode_launcher_monochrome.xml').write_text(MONOCHROME, encoding='utf-8')
    preview = Image.new('RGB', (720, 400), '#e7e9f0')
    visible = background.crop((72, 72, 360, 360)).resize((300, 300), Image.Resampling.LANCZOS)
    for x, radius, label in ((30, 150, 'Circle'), (390, 68, 'Rounded square')):
        mask = Image.new('L', (300, 300))
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, 299, 299), radius=radius, fill=255)
        preview.paste(visible, (x, 30), mask)
        ImageDraw.Draw(preview).text((x + 110, 355), label, fill='#111827')
    preview_path = REPO / 'artifacts/apk/launcher-preview.png'
    preview_path.parent.mkdir(parents=True, exist_ok=True)
    preview.save(preview_path)
    print('Generated launcher resources and', preview_path)


if __name__ == '__main__':
    main()
