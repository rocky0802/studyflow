"""Multi-scale recognition for upright handwritten pages, using one CPU model."""
from collections import Counter
import re

import cv2
import numpy as np
from PIL import Image


def _bounds(box):
    x, y = box.min(axis=0)
    right, bottom = box.max(axis=0)
    return x, y, right, bottom


def _overlap(a, b):
    x, y, right, bottom = a
    u, v, end, base = b
    return (min(right, end) - max(x, u) > .5 * min(right - x, end - u)
            and min(bottom, base) - max(y, v) > .5 * min(bottom - y, base - v))


def _read(engine, image, scale):
    width, height = image.size
    resized = image if scale == 1 else image.resize((max(1, round(width * scale)), max(1, round(height * scale))))
    result = engine(resized, use_cls=False, text_score=.35)
    factor = np.array([width / resized.width, height / resized.height])
    for i, text in enumerate(result.txts or ()):
        box = result.boxes[i] * factor
        yield box, text, float(result.scores[i])


def _merge(primary, secondary):
    # Do not concatenate two full transcripts: overlapping detections are the same ink.
    bounds = [_bounds(line[0]) for line in primary]
    merged = list(primary)
    for line in secondary:
        rect = _bounds(line[0])
        hits = [i for i, prior in enumerate(bounds) if _overlap(rect, prior)]
        if not hits:
            if line[2] >= .75:
                merged.append(line)
                bounds.append(rect)
        elif len(hits) == 1:
            i = hits[0]
            _, text, score = merged[i]
            if score < .75 and line[2] > score + .12 and len(line[1]) >= len(text):
                merged[i] = line
                bounds[i] = rect
    # Keep cells within a row in left-to-right order despite small baseline variations.
    ordered = sorted(merged, key=lambda line: line[0][:, 1].mean())
    row = []
    for line in ordered:
        _, top, _, bottom = _bounds(line[0])
        if row and line[0][:, 1].mean() - center > .45 * (bottom - top):
            yield from sorted(row, key=lambda entry: entry[0][:, 0].min())
            row = []
        if not row:
            center = line[0][:, 1].mean()
        row.append(line)
    yield from sorted(row, key=lambda entry: entry[0][:, 0].min())


# A superscript ending can survive detection even when the leading digit is lost.
_ordinal = re.compile(r"^([0-9lIoOqg]*)(st|nd|rd|th)(?=\s|$)", re.I)
_cardinal = re.compile(r"^[ToOlI]{1,3}(?=\s+(?:ten|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred)\b)", re.I)
_small_ordinals = "zeroth first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth twentieth".split()


def _suffix(number):
    return "th" if 10 <= number % 100 <= 20 else {1: "st", 2: "nd", 3: "rd"}.get(number % 10, "th")


def _numeric_prefixes(engine, rgb, lines):
    patches, targets = [], []
    remaining_bytes = 32 * 1024 * 1024

    def collect(patch, index):
        nonlocal remaining_bytes
        if patch.nbytes <= remaining_bytes and len(patches) < 480:
            patches.append(patch)
            targets.append(index)
            remaining_bytes -= patch.nbytes

    for index, (box, text, score) in enumerate(lines):
        ordinal = _ordinal.match(text)
        if ordinal:
            digits, suffix = ordinal.groups()
            if len(digits) > 6 or (digits.isdigit() and _suffix(int(digits)) == suffix.lower()):
                continue
        elif not _cardinal.match(text):
            continue
        x, y, right, bottom = map(round, _bounds(box))
        height = bottom - y
        if height < 8 or height > 512 or len(patches) >= 480 or remaining_bytes < 1024:
            continue
        # Isolate the prefix so the rest of a long line doesn't compress the digits.
        for padding in (0, round(.12 * height), round(.22 * height)):
            part = rgb[max(0, y-padding):bottom, max(0, x-padding):min(right+padding, x+round(1.85*height))]
            if not part.size:
                continue
            patch = cv2.copyMakeBorder(part, 4, 4, 4, 4, cv2.BORDER_CONSTANT, value=(255, 255, 255))
            # Keep the width of a tight box as another view of isolated labels.
            if ordinal and not padding and right - x < 2 * height:
                isolated = rgb[max(0, y-round(.18*height)):bottom-round(.1*height),
                               max(0, x-round(.14*height)):right+round(.25*height)]
                if isolated.size:
                    collect(cv2.copyMakeBorder(isolated, 4, 4, 4, 4, cv2.BORDER_CONSTANT, value=(255, 255, 255)), index)
            for stretch in (1., 1.3, 1.6):
                collect(cv2.resize(patch, None, fx=stretch, fy=1), index)
    if not patches:
        return

    votes = {}
    for start in range(0, len(patches), 48):
        result = engine.recognize_txt(patches[start:start+48])
        for target, reading in zip(targets[start:start+48], result.txts or ()):
            if _cardinal.match(lines[target][1]):
                # Require a complete numeric token. A lone digit can be a truncated crop.
                number = re.match(r"^(\d+[oO]?)(?=\s|$)", reading.strip())
                if number:
                    candidate = number[1].lower().replace("o", "0")
                    if len(candidate) == len(_cardinal.match(lines[target][1])[0]):
                        votes.setdefault(target, Counter())[candidate] += 1
                continue
            match = re.match(r"^(\d{1,6})(st|nd|rd|th)?", reading.strip(), re.I)
            if match:
                digits, suffix = match.groups()
                if not suffix or _suffix(int(digits)) == suffix.lower():
                    votes.setdefault(target, Counter())[digits] += 1

    for i, tally in votes.items():
        box, text, score = lines[i]
        ordinal = _ordinal.match(text)
        digits, count = tally.most_common(1)[0]
        if ordinal:
            # A same-row spelling can resolve competing readings of a short label.
            following = text[ordinal.end():].strip()
            if not following and i + 1 < len(lines):
                other = lines[i + 1]
                if abs(other[0][:, 1].mean() - box[:, 1].mean()) < .5 * np.ptp(box[:, 1]):
                    following = other[1].strip()
            word = following.lower().split(' ')[0]
            if word in _small_ordinals:
                digits = str(_small_ordinals.index(word))
                if not tally[digits] and ordinal[1].lower().translate(str.maketrans("qglio", "98110")) != digits:
                    continue
            elif count < 3:
                continue
            replacement = digits + _suffix(int(digits))
            end = ordinal.end()
        else:
            if count < 3:
                continue
            replacement = digits
            end = _cardinal.match(text).end()
        lines[i] = (box, replacement + text[end:], score)


def read_notes(engine, image: Image.Image):
    primary = list(_read(engine, image, 1))
    secondary = list(_read(engine, image, .78))
    lines = list(_merge(primary, secondary))
    initial = [text for _, text, _ in lines]
    _numeric_prefixes(engine, np.asarray(image), lines)
    for previous, (box, text, score) in zip(initial, lines):
        if score >= .5:
            # A handwritten minus can look like the numeral 一. Leave it as read.
            needs_review = text != previous or bool(re.search(r"一(?=[0-9])", text))
            yield box, text, score, needs_review
