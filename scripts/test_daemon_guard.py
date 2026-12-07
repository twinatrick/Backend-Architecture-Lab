"""驗證主機互斥與容量門禁，不接觸真實 Docker 或主機掛載。"""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml

PROJECT_ROOT = Path(__file__).resolve().parents[1]
GUARD_SOURCE = PROJECT_ROOT / "scripts/ci/acquire_daemon_lock.sh"


@unittest.skipUnless(shutil.which("flock") and shutil.which("sh"), "需要 Linux flock 與 sh")
class DaemonGuardTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.directory = Path(self.temporary.name)
        self.lock_directory = self.directory / "locks"
        self.lock_directory.mkdir()
        (self.lock_directory / ".contract").write_text("m8-project-filesystem-lock-v1\n")
        self.guard = self.directory / "guard.sh"
        self.guard.write_text(GUARD_SOURCE.read_text(encoding="utf-8").replace(
            "/gitlab-maintenance-locks", str(self.lock_directory)), encoding="utf-8")
        self.bin_directory = self.directory / "bin"
        self.bin_directory.mkdir()
        fake_df = self.bin_directory / "df"
        fake_df.write_text(
            '#!/bin/sh\nprintf "Filesystem 1024-blocks Used Available Capacity Mounted on\\n"\n'
            'printf "host-root 100 10 90 %s%% %s\\n" "$TEST_PERCENT" "$2"\n')
        fake_df.chmod(0o700)
        self.environment = dict(os.environ, TEST_PERCENT="69",
            PATH=str(self.bin_directory) + os.pathsep + os.environ["PATH"])

    def run_guard(self, mode: str) -> subprocess.CompletedProcess:
        statement = f'DAEMON_LOCK_MODE={mode} . "{self.guard}"; echo EXECUTED'
        return subprocess.run(["sh", "-ec", statement],
            env=self.environment, capture_output=True, text=True, timeout=10)

    def test_rejects_at_threshold_and_above(self) -> None:
        for percent in ("90", "99", "100", "invalid"):
            with self.subTest(percent=percent):
                self.environment["TEST_PERCENT"] = percent
                result = self.run_guard("build")
                self.assertEqual(result.returncode, 75)
                self.assertNotIn("EXECUTED", result.stdout)

    def test_allows_below_threshold_and_cleanup_at_high_watermark(self) -> None:
        self.environment["TEST_PERCENT"] = "89"
        self.assertEqual(self.run_guard("build").returncode, 0)
        self.environment["TEST_PERCENT"] = "99"
        for mode in ("deploy", "cleanup"):
            self.assertEqual(self.run_guard(mode).returncode, 0)

    def test_missing_mount_fails_closed(self) -> None:
        (self.lock_directory / ".contract").unlink()
        self.assertEqual(self.run_guard("build").returncode, 75)

    def test_lock_remains_held_after_source_returns(self) -> None:
        marker = self.directory / "ready"
        holder = subprocess.Popen(["sh", "-ec",
            f'DAEMON_LOCK_MODE=build . "{self.guard}"; touch "{marker}"; read answer'],
            env=self.environment, stdin=subprocess.PIPE, stdout=subprocess.PIPE)
        self.addCleanup(lambda: holder.poll() is None and holder.kill())
        self.assertIn("Docker", holder.stdout.readline().decode())
        attempt = subprocess.run(["flock", "-n",
            str(self.lock_directory / "docker-daemon.lock"), "true"], check=False)
        self.assertNotEqual(attempt.returncode, 0)
        holder.communicate(b"done\n", timeout=5)
        self.assertEqual(subprocess.run(["flock", "-n",
            str(self.lock_directory / "docker-daemon.lock"), "true"], check=False).returncode, 0)


class DaemonGuardContractTest(unittest.TestCase):
    def test_every_daemon_job_and_after_script_acquires_host_lock(self) -> None:
        configuration = yaml.safe_load((PROJECT_ROOT / ".gitlab-ci.yml").read_text())
        for job, mode in (("testcontainers-integration", "integration"),
                ("docker-images-build", "build"), ("deploy-cluster", "deploy")):
            self.assertIn(f"DAEMON_LOCK_MODE={mode} . scripts/ci/acquire_daemon_lock.sh",
                "\n".join(configuration[job]["before_script"]))
        self.assertEqual(configuration["docker-images-build"]["after_script"][0],
            "DAEMON_LOCK_MODE=cleanup . scripts/ci/acquire_daemon_lock.sh")
        self.assertIn("df -P \"$DAEMON_LOCK_DIRECTORY\"", GUARD_SOURCE.read_text())


if __name__ == "__main__":
    unittest.main()
