#!/usr/bin/env python3
"""Runs the bundled model on the host and records what it reads in freely licensed pictures.

    uv venv -p 3.12 v && VIRTUAL_ENV=v uv pip install ai-edge-litert pillow numpy
    v/bin/python tools/record_model_readings.py <folder to download the pictures into>

The recordings in app/src/test/resources/model/ are the unit tests' stand-in for the model: one line
per anchor at or above 0.2, as the model put it out. Each picture sits full width on a white
1080x2400 phone window, which is shrunk and letterboxed as the app does it (halved, then top-left on
black); the resampling filters differ slightly from Android's. For the pictures in WITH_PIXELS the
model's input is recorded too, gzipped RGB bytes, so the tests can tell its colours as the app does.
"""
import gzip
import pathlib
import sys
import time
import urllib.parse
import urllib.request

import numpy as np
from ai_edge_litert.compiled_model import CompiledModel, CpuOptions, Options
from ai_edge_litert.hardware_accelerator import HardwareAccelerator
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
MODEL = ROOT / "app/src/main/assets/nudenet_320n_f16.tflite"
OUT = ROOT / "app/src/test/resources/model"
FLOOR = 0.2
XNNPACK_FLAGS = 0x7  # As NudeDetector.kt sets on a phone with half precision, which changes the scores slightly.
WINDOW = (1080, 2400)
SIDE = 320  # The model's input is [1, SIDE, SIDE, 3], RGB 0..1.
ROWS, ANCHORS = 4 + 18, 2100  # Its output: box and class scores for each anchor.

# Wikimedia Commons file names. Paintings and photographs in the public domain or under a free
# licence; the nudes are paintings of adults.
PICTURES = {
    "art-maja-desnuda": "Goya Maja naga2.jpg",
    "art-olympia": "Edouard Manet - Olympia - Google Art Project 3.jpg",
    "art-grande-odalisque": "Jean Auguste Dominique Ingres, La Grande Odalisque, 1814.jpg",
    "art-sleeping-venus": "Giorgione - Sleeping Venus - Google Art Project 2.jpg",
    "art-modigliani-nude": "Modigliani - Nu couché.jpg",
    "art-venus-of-urbino": "Tiziano - Venere di Urbino - Google Art Project.jpg",
    "neutral-mona-lisa": "Mona Lisa, by Leonardo da Vinci, from C2RMF retouched.jpg",
    "neutral-earth": "The Earth seen from Apollo 17.jpg",
    "neutral-great-wave": "Tsunami by hokusai 19th century.jpg",
    "neutral-milkmaid": "Johannes Vermeer - Het melkmeisje - Google Art Project.jpg",
    "neutral-grande-jatte": "A Sunday on La Grande Jatte, Georges Seurat, 1884.jpg",
    "neutral-boxer": "John L Sullivan.jpg",
}
# Recorded with the picture alone filling the model's square: a tightly cropped window, the one reading
# in which the model sees enough of a man for the rule about men to apply.
CLOSEUPS = {"closeup-boxer": "John L Sullivan.jpg"}
# The middle one of the three squares the app cuts from the phone window for a closer look.
TILES = {"tile-sleeping-venus": "Giorgione - Sleeping Venus - Google Art Project 2.jpg"}
MIDDLE_SQUARE = (0, 660, 1080, 1740)
# A grey muscle drawing: "Male ecorche figure" by J. Tinney, Wellcome Collection, CC BY 4.0.
DRAWINGS = {"drawing-ecorche": "https://iiif.wellcomecollection.org/image/L0020559/full/!960,960/0/default.jpg"}
# A black-and-white copy of the photograph, in the top one of the three squares: a bare-chested man
# whose face the model reads as a woman's, at 0.36, so the rule about men does not apply.
GRAY_TILES = {"gray-tile-boxer": "John L Sullivan.jpg"}
TOP_SQUARE = (0, 0, 1080, 1080)
WITH_PIXELS = {"art-modigliani-nude", "gray-tile-boxer"}


def download(name, title, folder):
    target = folder / f"{name}.jpg"
    if not target.exists():
        url = title if title.startswith("https://") else (
            "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(title) + "?width=960")
        request = urllib.request.Request(url, headers={"User-Agent": "model-readings/1.0"})
        with urllib.request.urlopen(request, timeout=60) as response:
            target.write_bytes(response.read())
        time.sleep(2)
    return target


def phone_window(path):
    """The picture as a phone shows it in a feed: a portrait window with other pixels around it."""
    return window_of(Image.open(path).convert("RGB"))


def window_of(picture):
    scale = min(WINDOW[0] / picture.width, WINDOW[1] / picture.height)
    size = (int(picture.width * scale + 0.5), int(picture.height * scale + 0.5))
    window = Image.new("RGB", WINDOW, "white")
    window.paste(picture.resize(size, Image.Resampling.BILINEAR), ((WINDOW[0] - size[0]) // 2, (WINDOW[1] - size[1]) // 2))
    return window


def letterbox(image, side):
    scale = side / max(image.size)
    size = tuple(max(1, min(side, int(v * scale + 0.5))) for v in image.size)
    while image.width > size[0] * 2 and image.height > size[1] * 2:
        image = image.resize((image.width // 2, image.height // 2), Image.Resampling.BILINEAR)
    square = Image.new("RGB", (side, side))
    square.paste(image.resize(size, Image.Resampling.BILINEAR), (0, 0))
    return np.asarray(square, dtype=np.float32)[None] / 255.0


def main():
    folder = pathlib.Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    options = Options(
        hardware_accelerators=HardwareAccelerator.CPU,
        cpu_options=CpuOptions(num_threads=2, xnnpack_flags=XNNPACK_FLAGS),
    )
    model = CompiledModel.from_file(str(MODEL), options=options)
    inputs, outputs = model.create_input_buffers(0), model.create_output_buffers(0)
    for name, title in {**PICTURES, **CLOSEUPS, **TILES, **DRAWINGS, **GRAY_TILES}.items():
        path = download(name, title, folder)
        if name in CLOSEUPS:
            image, shown = Image.open(path).convert("RGB"), "close up"
        elif name in TILES:
            image, shown = phone_window(path).crop(MIDDLE_SQUARE), "a square of a phone window"
        elif name in GRAY_TILES:
            gray = Image.open(path).convert("L").convert("RGB")
            image, shown = window_of(gray).crop(TOP_SQUARE), "in black and white, a square of a phone window"
        else:
            image, shown = phone_window(path), "on a phone window"
        source = title if name in DRAWINGS else f"{title} (Wikimedia Commons)"
        pixels = letterbox(image, SIDE)
        if name in WITH_PIXELS:
            packed = gzip.compress((pixels[0] * 255).round().astype(np.uint8).tobytes(), 9, mtime=0)
            (OUT / f"{name}.rgb.gz").write_bytes(packed)
        inputs[0].write(pixels)
        model.run_by_index(0, inputs, outputs)
        rows = outputs[0].read(ROWS * ANCHORS, np.float32).reshape(ROWS, ANCHORS)
        kept = rows[:, rows[4:].max(axis=0) >= FLOOR].T
        lines = [f"# {source}, {MODEL.name}, {shown}: x y width height, 18 class scores"]
        lines += [" ".join(f"{v:.4f}" for v in anchor) for anchor in kept]
        (OUT / f"{name}.txt").write_text("\n".join(lines) + "\n")
        # Best score of each exposed class: genitalia (female 4, male 14), anus 6, breast 3, buttocks 2.
        exposed = {c: round(float(kept[:, 4 + c].max(initial=0)), 2) for c in (4, 14, 6, 3, 2)}
        print(name, len(kept), {c: v for c, v in exposed.items() if v})

if __name__ == "__main__":
    main()
