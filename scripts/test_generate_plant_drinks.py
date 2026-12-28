import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


class DonorPreflightTest(unittest.TestCase):
    def setUp(self):
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        repo = Path(__file__).resolve().parents[1]
        self.resources = self.root / 'src/main/resources'
        for path in ('scripts/generate_plant_drinks.py', 'src/main/resources/drinks.json',
                     'src/main/resources/assets/water_collection/lang/en_us.json'):
            dst = self.root / path
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(repo / path, dst)
        self.donors = self.root / 'assets-source'
        self.donors.mkdir()
        self.cider = self.donors / 'apple_cider.png'
        shutil.copyfile(repo / 'assets-source/apple_cider.png', self.cider)

    def run_generator(self, *args):
        result = subprocess.run([sys.executable, '-B', '-O', str(self.root / 'scripts/generate_plant_drinks.py'), *args],
                                text=True, capture_output=True)
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.resources / 'assets/water_collection/textures').exists())
        return result.stderr

    def test_requires_both_donors_even_without_generated_textures(self):
        self.assertIn('Missing required plant-drink donor:', self.run_generator('--check'))
        self.assertIn('melon_juice.png', self.run_generator('--check'))
        self.cider.unlink()
        self.assertIn('apple_cider.png', self.run_generator('--check'))

    def test_mismatched_bytes_fail_even_with_optimized_interpreter(self):
        self.cider.write_bytes(b'not an authored donor')
        for mode in ((), ('--check',)):
            self.assertIn('Plant-drink donor digest mismatch:', self.run_generator(*mode))
