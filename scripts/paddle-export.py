# -*- coding: utf-8 -*-
"""PaddleOCR modellerini ONNX'e çevirir (bilgisayarda). Ayrı ortam: ocr-train/paddle/venv-export
(paddlepaddle==3.1.0 paddle2onnx==2.0.2rc3 onnx==1.17.0 onnxruntime pyyaml setuptools; Windows'ta başka
sürümlerde dönüştürücü açılmadı).

  python scripts/paddle-export.py            -> çevir
  python scripts/paddle-export.py --check 4  -> Paddle ile ONNX Runtime çıktısını karşılaştır

Kaynak modeller: PaddleOCR (Apache 2.0), ~/.paddlex/official_models/ ; eğitilmiş: ocr-train/paddle/ft1/infer
Çıktı: app/src/main/assets/paddle/{det.onnx, rec.onnx, chars.txt}  (hazır modeller, depoya girer)
       ocr-train/paddle/export/rec-puzyr.onnx                      (eğitilmiş; depoya GİRMEZ)
"""
import subprocess
import sys
from pathlib import Path

import numpy as np
import onnx
import yaml

ROOT = Path(__file__).resolve().parents[1]
OFFICIAL = Path.home() / ".paddlex/official_models"
ASSETS = ROOT / "app/src/main/assets/paddle"
EXPORT = ROOT / "ocr-train/paddle/export"
MODELS = {
    # ad: (kaynak klasör, hedef dosya, puzyr.min_width)
    "det": (OFFICIAL / "PP-OCRv5_mobile_det", ASSETS / "det.onnx", None),
    "rec": (OFFICIAL / "eslav_PP-OCRv5_mobile_rec", ASSETS / "rec.onnx", 320),
    "puzyr": (ROOT / "ocr-train/paddle/ft1/infer", EXPORT / "rec-puzyr.onnx", 480),
}


def characters(folder):
    c = yaml.safe_load((folder / "inference.yml").read_text(encoding="utf-8"))
    return c["PostProcess"]["character_dict"]


def convert():
    ASSETS.mkdir(parents=True, exist_ok=True)
    EXPORT.mkdir(parents=True, exist_ok=True)
    exe = Path(sys.executable).with_name("paddle2onnx.exe")
    for name, (src, dst, width) in MODELS.items():
        subprocess.run([str(exe), "--model_dir", str(src), "--model_filename", "inference.json",
                        "--params_filename", "inference.pdiparams", "--save_file", str(dst)], check=True)
        if width:
            m = onnx.load(str(dst))
            del m.metadata_props[:]
            p = m.metadata_props.add()
            p.key, p.value = "puzyr.min_width", str(width)
            onnx.save(m, str(dst))
        print(f"{name}: {dst.relative_to(ROOT)} {dst.stat().st_size / 1e6:.1f} MB")
    chars = characters(MODELS["rec"][0])
    assert chars == characters(MODELS["puzyr"][0]), "karakter listeleri farklı"
    (ASSETS / "chars.txt").write_bytes(("\n".join(chars) + "\n").encode("utf-8"))
    print("chars.txt", len(chars))


def check(n):
    import onnxruntime as ort
    from paddle.inference import Config, create_predictor
    rng = np.random.default_rng(1)
    for name, (src, dst, width) in MODELS.items():
        cfg = Config(str(src / "inference.json"), str(src / "inference.pdiparams"))
        cfg.disable_gpu()
        cfg.disable_glog_info()
        pred = create_predictor(cfg)
        sess = ort.InferenceSession(str(dst), providers=["CPUExecutionProvider"])
        worst, shape_out = 0.0, None
        for i in range(n):
            shape = (1, 3, 320 + 32 * i, 256) if name == "det" else (1, 3, 48, width + 80 * i)
            x = rng.uniform(-1, 1, shape).astype(np.float32)
            h = pred.get_input_handle(pred.get_input_names()[0])
            h.reshape(shape)
            h.copy_from_cpu(x)
            pred.run()
            a = pred.get_output_handle(pred.get_output_names()[0]).copy_to_cpu()
            b = sess.run(None, {sess.get_inputs()[0].name: x})[0]
            worst = max(worst, float(np.abs(a - b).max()))
            shape_out = b.shape
        print(f"{name}: en büyük fark {worst:.2e}, çıktı {shape_out}, girdi adı {sess.get_inputs()[0].name}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    if "--check" in sys.argv:
        check(int(sys.argv[sys.argv.index("--check") + 1]))
    else:
        convert()
