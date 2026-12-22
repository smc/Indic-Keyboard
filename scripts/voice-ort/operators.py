"""Print required kernels for the released packs and the app's built-in models."""
import argparse
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

import onnxruntime as ort


def collect_models(root, packs, java):
    for code in ("en", "hi", "kn", "ml", "te"):
        directory = root / code
        directory.mkdir()
        with zipfile.ZipFile(packs / f"voice-{code}.zip") as archive:
            for name in archive.namelist():
                if name.endswith((".onnx", ".ort")):
                    if name != Path(name).name:
                        raise ValueError(f"Unexpected path in voice pack: {name}")
                    archive.extract(name, directory)
        if not any(directory.iterdir()):
            raise ValueError(f"Missing models for {code}")

    for name in ("nemo80.onnx", "silero-vad-16k.onnx"):
        shutil.copyfile(java / "online/assets/koyal" / name, root / name)

    # Moonshine 0.1.6 also ships an ORT FlatBuffer inside the native library.
    # ORTM is the file identifier immediately following the root offset.
    image = (java / "native/build/ortNative/jni/arm64-v8a/libmoonshine.so").read_bytes()
    if image.count(b"ORTM") != 1 or image.find(b"ORTM") < 4:
        raise ValueError("Review embedded models in this Moonshine version")
    (root / "embedded.ort").write_bytes(image[image.index(b"ORTM") - 4:])

    # Retain both original operators and portable fusions. Avoid NCHWc and
    # other host-specific layout optimizations on the build machine.
    for i, path in enumerate(sorted(root.rglob("*.onnx"))):
        options = ort.SessionOptions()
        options.intra_op_num_threads = 2
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
        options.optimized_model_filepath = str(root / f"optimized{i}.ort")
        ort.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ort_source", type=Path)
    parser.add_argument("pack_dir", type=Path)
    args = parser.parse_args()
    if ort.__version__ != "1.24.1":
        parser.error("Use onnxruntime==1.24.1")
    tool = args.ort_source / "tools/python/create_reduced_build_config.py"
    ops = {}
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        collect_models(root, args.pack_dir, Path(__file__).resolve().parents[2] / "java")
        for kind in ("ONNX", "ORT"):
            out = root / f"{kind}.config"
            subprocess.run([sys.executable, tool, "-f", kind, root, out],
                           check=True, stdout=sys.stderr)
            for line in out.read_text().splitlines():
                if line and not line.startswith("#"):
                    domain, version, names = line.split(";")
                    ops.setdefault((domain, version), set()).update(names.split(","))
    for (domain, version), names in sorted(ops.items()):
        print(domain, version, ",".join(sorted(names)), sep=";")


if __name__ == "__main__":
    main()
