"""Runner bootstrap orchestration tests; no Docker daemon or registration token."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / 'scripts/setup-runner.sh'
REPO = 'https://github.com/eagleeye-framework/eagle-eye'


class SetupRunnerTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / 'docker.sock').touch()
        stat = self.root / 'stat'
        stat.write_text('#!/bin/sh\nif [ \"$2\" = %F ]; then echo socket; else echo 1234; fi\n')
        stat.chmod(0o755)
        self.log = self.root / 'calls.jsonl'
        docker = self.root / 'docker'
        docker.write_text('''#!/usr/bin/env python3
import json,os,sys
from pathlib import Path
args=sys.argv[1:]
with open(os.environ['TEST_LOG'],'a') as f: f.write(json.dumps(args)+'\\n')
if args[0]==os.environ.get('FAIL_COMMAND'): sys.exit(9)
if args[0]=='info': print('linux')
elif args[:2]==['container','inspect']: sys.exit(0 if os.environ.get('EXISTING') else 1)
elif args[0]=='inspect': print(os.environ.get('EXISTING_REPO','https://github.com/eagleeye-framework/eagle-eye'))
elif args[0]=='run':
 if '--entrypoint' in args:
  entry=args[args.index('--entrypoint')+1]
  if entry=='id': print('1001')
  elif entry=='test': sys.exit(0 if os.environ.get('REGISTERED') else 1)
  elif entry=='python3' and os.environ.get('STATE_REPO_MISMATCH'): sys.exit(6)
 elif './config.sh' in args and os.environ.get('REGISTER_FAIL'): sys.exit(8)
 else: print('runner-id')
''')
        docker.chmod(0o755)
        install = self.root / 'install'
        install.write_text('#!/bin/sh\nexit 0\n')
        install.chmod(0o755)
        sudo = self.root / 'sudo'
        sudo.write_text('#!/bin/sh\nexec "$@"\n')
        sudo.chmod(0o755)
        self.env = dict(os.environ, PATH=str(self.root)+':'+os.environ['PATH'],
                        TEST_LOG=str(self.log), TMPDIR=str(self.root),
                        EAGLE_EYE_RUNNER_WORK=str(self.root / 'work'),
                        EAGLE_EYE_RUNNER_DOCKER_SOCKET=str(self.root / 'docker.sock'))

    def run_setup(self, **overrides):
        result = subprocess.run(['bash', str(SCRIPT)], env=self.env | overrides,
                                capture_output=True, text=True)
        calls = [json.loads(line) for line in self.log.read_text().splitlines()] if self.log.exists() else []
        return result, calls

    def test_build_register_start_and_clean_up(self):
        result, calls = self.run_setup()
        self.assertEqual(result.returncode, 0, result.stderr)
        build = next(c for c in calls if c[0] == 'build')
        self.assertFalse(Path(build[-1]).exists())
        registration = next(c for c in calls if './config.sh' in c)
        self.assertNotIn('--token', registration)
        self.assertEqual(registration[registration.index('--url')+1], REPO)
        start = next(c for c in calls if './run.sh' in c)
        self.assertEqual(start[start.index('--network')+1], 'host')
        self.assertIn('unless-stopped', start)
        self.assertIn(f'type=bind,src={self.root}/work,dst={self.root}/work', start)
        self.assertIn(f'type=bind,src={self.root}/docker.sock,dst=/var/run/docker.sock', start)

    def test_existing_runner_starts_without_build_or_registration(self):
        result, calls = self.run_setup(EXISTING='1')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(['start', 'eagle-eye-runner'], calls)
        self.assertFalse(any(c[0] in ('build','run') for c in calls))

    def test_name_collision_does_not_start_foreign_container(self):
        result, calls = self.run_setup(EXISTING='1', EXISTING_REPO='https://github.com/example/other')
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any(c[0]=='start' for c in calls))

    def test_registered_volume_skips_registration(self):
        result, calls = self.run_setup(REGISTERED='1')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse(any('./config.sh' in c for c in calls))
        self.assertTrue(any('./run.sh' in c for c in calls))

    def test_registration_failure_prevents_start_and_cleans_build(self):
        result, calls = self.run_setup(REGISTER_FAIL='1')
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any('./run.sh' in c for c in calls))
        self.assertEqual(list(self.root.glob('eagle-eye-runner-build.*')), [])

    def test_failed_build_prevents_registration(self):
        result, calls = self.run_setup(FAIL_COMMAND='build')
        self.assertEqual(result.returncode, 9)
        self.assertFalse(any('./config.sh' in c or './run.sh' in c for c in calls))

    def test_foreign_registration_volume_is_not_started(self):
        result, calls = self.run_setup(REGISTERED='1', STATE_REPO_MISMATCH='1')
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any('./run.sh' in c for c in calls))


if __name__ == '__main__':
    unittest.main()
