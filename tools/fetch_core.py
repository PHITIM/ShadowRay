# 下载项目固定版本的 Android 核心绑定，只依赖 Python 标准库。
"""Fetch the Android libXray binding pinned by ShadowRay, using only Python's standard library."""
from hashlib import sha256
from pathlib import Path
from shutil import copyfileobj
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from zipfile import ZipFile

URL = "https://github.com/XTLS/libXray/releases/download/v26.11.9/libxray-android.zip"
ZIP_SHA = "1b1aa12124a7112af983a6cea74c77f27aadc6b650acf3c5a57019619ba9fa48"
AAR_SHA = "4ddb0608ffee6e642ab9cda056c37df0b420a6b1e2be7292de33a1a3f3ca7a9a"


# 以分块读取方式核对摘要，避免将整个压缩包一次读入内存。
def verify(path, expected):
    digest = sha256()
    with path.open("rb") as data:
        for block in iter(lambda: data.read(1024 * 1024), b""):
            digest.update(block)
    if digest.hexdigest() != expected:
        raise SystemExit(f"SHA-256 mismatch for {path.name}. Existing files were not replaced.")


def main():
    target = Path(__file__).resolve().parents[1] / "app/libs/libXray.aar"
    target.parent.mkdir(parents=True, exist_ok=True)
    # 已有文件也要重新校验，避免误用其他版本。
    if target.exists():
        verify(target, AAR_SHA)
    else:
        # 在目标目录内暂存下载结果，分别校验发行包和解出的 AAR。
        with TemporaryDirectory(dir=target.parent) as temp:
            archive = Path(temp) / "libxray-android.zip"
            with urlopen(URL, timeout=90) as response, archive.open("wb") as output:
                copyfileobj(response, output)
            verify(archive, ZIP_SHA)
            with ZipFile(archive) as package:
                binding = Path(package.extract("libxray-android/libXray.aar", temp))
            verify(binding, AAR_SHA)
            binding.replace(target)
    print("Verified libXray v26.11.9 in app/libs/libXray.aar")


if __name__ == "__main__":
    main()
