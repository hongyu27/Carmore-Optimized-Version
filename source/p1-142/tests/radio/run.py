"""Run isolated host JVM tests for DirectRadio using a fake Android API and network."""
from pathlib import Path
import shutil
import subprocess
import tempfile


TESTS = Path(__file__).resolve().parent
RADIO = TESTS.parents[1] / "src/com/carmore/p1/DirectRadio.java"


def main():
    javac = shutil.which("javac")
    java = shutil.which("java")
    if not javac or not java:
        raise SystemExit("Install a JDK with --release 8 support and add java and javac to PATH.")
    source = RADIO.read_text(encoding="utf-8")
    # Both concrete JDK interface types are final. Substitute their imports in a
    # disposable copy to test the real selection and cleanup code without a NIC.
    for name in ("InterfaceAddress", "NetworkInterface", "DatagramSocket"):
        line = f"import java.net.{name};"
        if source.count(line) != 1:
            raise SystemExit(f"Review the test fixture for {name} after the source changed.")
        source = source.replace(line, f"import fixture.{name};")

    with tempfile.TemporaryDirectory(prefix=".radio-build-", dir=TESTS) as folder:
        dest = Path(folder)
        (dest / "DirectRadio.java").write_text(source, encoding="utf-8")
        # .stub files are deliberately excluded from builds that collect *.java.
        for stub in TESTS.rglob("*.java.stub"):
            path = dest / stub.relative_to(TESTS).with_suffix("")
            path.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(stub, path)
        (dest / "classes").mkdir()
        files = sorted(str(path.relative_to(dest)) for path in dest.rglob("*.java"))
        subprocess.run(
            [javac, "--release", "8", "-Xlint:all,-options", "-encoding", "UTF-8",
             "-d", "classes", *files],
            cwd=dest, check=True, timeout=60,
        )
        subprocess.run(
            [java, "-ea", "-cp", "classes", "com.carmore.p1.DirectRadioTest"],
            cwd=dest, check=True, timeout=30,
        )


if __name__ == "__main__":
    main()
