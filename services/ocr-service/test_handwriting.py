"""Deterministic checks for the team's post-processing, independent of model weights."""
from types import SimpleNamespace
from unittest import TestCase
from unittest.mock import Mock, patch

import numpy as np
from PIL import Image

from handwriting import _merge, _numeric_prefixes, read_notes


def box(x, y):
    return np.array([[x, y], [x + 48, y], [x + 48, y + 20], [x, y + 20]])


class HandwritingTests(TestCase):
    def test_merge_preserves_order_and_replaces_only_weak_overlaps(self):
        primary = [(box(100, 0), 'right', .94), (box(0, 1), 'le', .58)]
        secondary = [(box(1, 0), 'left', .89), (box(100, 1), 'wrong', .95),
                     (box(0, 50), 'bottom', .78), (box(0, 80), 'noise', .49)]
        self.assertEqual([line[1] for line in _merge(primary, secondary)], ['left', 'right', 'bottom'])

    def test_read_notes_flags_numeric_corrections_and_ambiguous_minus(self):
        engine = Mock()
        engine.recognize_txt.side_effect = lambda patches: SimpleNamespace(txts=['1st'] * len(patches))
        primary = [(box(0, 0), 'Ist first', .71), (box(0, 30), '\u4e0012', .86),
                   (box(0, 60), 'clear', .92)]
        with patch('handwriting._read', side_effect=[primary, []]):
            lines = list(read_notes(engine, Image.new('RGB', (150, 100), 'white')))
        self.assertEqual([line[1] for line in lines], ['1st first', '\u4e0012', 'clear'])
        self.assertEqual([line[3] for line in lines], [True, True, False])

    def test_prefix_candidates_are_bounded_and_batched(self):
        engine = Mock()
        engine.recognize_txt.return_value = SimpleNamespace(txts=[])
        lines = [(box(0, 0), 'Ist first', .77)] * 120
        _numeric_prefixes(engine, np.zeros((80, 120, 3), dtype=np.uint8), lines)
        batches = [call.args[0] for call in engine.recognize_txt.call_args_list]
        self.assertTrue(batches)
        self.assertLessEqual(max(map(len, batches)), 48)
        self.assertLessEqual(sum(map(len, batches)), 480)
        self.assertLessEqual(sum(p.nbytes for batch in batches for p in batch), 32 * 1024 * 1024)
