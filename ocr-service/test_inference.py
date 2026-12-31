"""Integration tests that load the actual PP-OCRv6 models."""
from io import BytesIO
from unittest import TestCase

from fastapi import HTTPException
from PIL import Image, ImageDraw, ImageFont

from app import engine, recognize


def bitmap(text=''):
    image = Image.new('RGB', (600, 140), 'white')
    if text:
        ImageDraw.Draw(image).text((25, 20), text, font=ImageFont.load_default(size=65), fill='black')
    data = BytesIO()
    image.save(data, 'PNG')
    return data.getvalue()


class InferenceTests(TestCase):
    def test_general_resets_handwriting_options(self):
        data = bitmap('Study 2026')
        first = recognize(data)
        self.assertTrue(first['blocks'])
        self.assertTrue(recognize(data, handwriting=True)['blocks'])
        self.assertFalse(engine.use_cls)
        self.assertEqual(recognize(data)['originalText'], first['originalText'])
        self.assertTrue(engine.use_cls)
        self.assertEqual(engine.text_score, .5)

    def test_blank_bitmap_has_no_fabricated_confidence(self):
        result = recognize(bitmap())
        self.assertEqual(result['originalText'], '')
        self.assertEqual(result['blocks'], [])
        self.assertNotIn('confidence', result)

    def test_rejects_invalid_image_before_inference(self):
        with self.assertRaises(HTTPException) as error:
            recognize(b'not an image')
        self.assertEqual(error.exception.status_code, 400)
