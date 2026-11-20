import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from web.simulation import PRESETS, Simulation, parse_structure

ROOT = Path(__file__).resolve().parents[1]


class AffineTest(unittest.TestCase):
    def test_every_java_iterate_on_all_structures(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run(
                [
                    "javac",
                    "--release",
                    "25",
                    "-d",
                    directory,
                    *sorted((ROOT / "myutil").glob("*.java")),
                    ROOT / "affine_animate/Affine.java",
                    ROOT / "tests/AffineReference.java",
                ],
                check=True,
                timeout=45,
            )
            for name, rate in [
                *((name, 0.9) for name in PRESETS),
                ("house", 0.65),
                ("bridge3", 0.8),
            ]:
                with self.subTest(preset=name, rate=rate):
                    text = (ROOT / "affine_animate" / f"{name}.data").read_text()
                    model = Simulation(parse_structure(text), rate)
                    output = subprocess.check_output(
                        [
                            "java",
                            "-Djava.awt.headless=true",
                            "-cp",
                            directory + os.pathsep + str(ROOT),
                            "affine_animate.AffineReference",
                            name,
                            str(rate),
                        ],
                        text=True,
                        timeout=25,
                    ).splitlines()
                    frames = [
                        line.split(",") for line in output if line.startswith("FRAME,")
                    ]
                    self.assertGreater(len(frames), 3)
                    for i, frame in enumerate(frames):
                        self.assertEqual(model.iteration, int(frame[1]))
                        if i:
                            self.assertEqual(model.augmented, float(frame[2]))
                        for index, expected in enumerate(frame[3:]):
                            self.assertEqual(model.x[index], float(expected))
                        model.advance(1)
                    self.assertTrue(model.done)
                    self.assertEqual(model.iteration, len(frames) - 1)
                    final = next(line for line in output if line.startswith("FINAL,"))
                    self.assertEqual(model.frame()[1], float(final.split(",")[1]))

    def test_input_validation_and_convergence(self) -> None:
        text = (ROOT / "affine_animate/house.data").read_text()
        for rate in (0.0, 1.0, float("nan")):
            with self.subTest(rate=rate), self.assertRaises(ValueError):
                Simulation(parse_structure(text), rate)
        for malformed in ("", "3 0 0 0 0 0 0 1 2 1 1 2 0 -1", text + " 1"):
            with self.subTest(malformed=malformed), self.assertRaises(ValueError):
                parse_structure(malformed)
        model = Simulation(parse_structure(text), 0.9)
        for _ in range(300):
            model.advance(1)
            if model.done:
                break
        self.assertTrue(model.done)
        self.assertLess(model.frame()[3], 1e-5)
