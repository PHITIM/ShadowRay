# 按 Android 架构下载并校验 TUIC 和 SSR 使用的独立辅助核心。
"""Fetch and verify the standalone TUIC/SSR helper for each Android ABI."""
from concurrent.futures import ThreadPoolExecutor
from gzip import open as unzip
from hashlib import sha256
from pathlib import Path
from shutil import copyfileobj
from tempfile import TemporaryDirectory
from urllib.request import urlopen

VERSION = "v1.19.35"
FILES = {
    "arm64-v8a": ("arm64-v8", "e4392f29e9f9858772570c5bac5e5e21d64e8cd7794759c2fdffad17a3201824"),
    "armeabi-v7a": ("armv7", "d11dd4bca33ef7e4c1d09a990e2c03a3f0105300946c73bb7fc840c35d89e08f"),
    "x86": ("386", "3a6089a529437b072985191757904402d2993ade17fd1a3084b45cbf65ac61f7"),
    "x86_64": ("amd64", "b1ebbd021eef483d04395cd51178ac2e875f31aeabb6325fbcc9bed852f21692"),
}


# 将 Android 的 ABI 名称映射到上游发布文件的架构名。
def fetch(abi):
    platform, digest = FILES[abi]
    url = f"https://github.com/MetaCubeX/mihomo/releases/download/{VERSION}/mihomo-android-{platform}-{VERSION}.gz"
    root = Path(__file__).resolve().parents[1] / "app/src/main/jniLibs" / abi
    root.mkdir(exist_ok=True, parents=True)
    # 在目标目录下解压临时文件，摘要匹配后才替换正式文件。
    with TemporaryDirectory(dir=root) as temp:
        archive = Path(temp) / "core.gz"
        with urlopen(url, timeout=120) as src, archive.open("wb") as dst:
            copyfileobj(src, dst)
        if sha256(archive.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Bad digest: {abi}")
        binary = Path(temp) / "core"
        with unzip(archive, "rb") as src, binary.open("wb") as dst:
            copyfileobj(src, dst)
        binary.chmod(0o755)
        binary.replace(root / "libmihomo.so")
        print("Verified", abi)


# 各架构独立下载，等待全部任务完成并传播任一下载错误。
if __name__ == "__main__":
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(fetch, FILES))
