"""Keep the Mongo health command intact through runner and shell argument parsing."""
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import tempfile
import unittest

WORKFLOW = Path(__file__).resolve().parents[1] / 'workflows/ci.yml'
EXPRESSION = 'quit(db.adminCommand({ping:1}).ok === 1 ? 0 : 1)'


def docker_options():
    block = re.search(r'options: >-\n((?: {10}.+\n)+)', WORKFLOW.read_text()).group(1)
    # The runner passes an argument string to Docker, not a Bash command.
    # Single quotes cannot group the outer --health-cmd value there.
    parser = shlex.shlex(' '.join(line.strip() for line in block.splitlines()), posix=True)
    parser.quotes = '"'
    parser.whitespace_split = True
    parser.commenters = ''
    return list(parser)


class WorkflowOptionsTest(unittest.TestCase):
    def test_eval_is_inside_the_single_health_command_argument(self):
        options = docker_options()
        self.assertNotIn('--eval', options)
        self.assertNotIn('--quiet', options)
        health = options[options.index('--health-cmd') + 1]
        self.assertEqual(shlex.split(health), ['mongosh', '--quiet', '--eval', EXPRESSION])

    def test_health_shell_passes_the_complete_expression_to_mongosh(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            executable = root / 'mongosh'
            executable.write_text('''#!/usr/bin/env python3
import json, os, sys
with open(os.environ['MONGOSH_ARGS'], 'w') as output:
    json.dump(sys.argv[1:], output)
''')
            executable.chmod(0o755)
            options = docker_options()
            health = options[options.index('--health-cmd') + 1]
            output = root / 'args.json'
            result = subprocess.run(['/bin/sh', '-c', health], capture_output=True, text=True,
                                    env=dict(os.environ, PATH=directory + ':' + os.environ['PATH'],
                                             MONGOSH_ARGS=str(output)))
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(json.loads(output.read_text()), ['--quiet', '--eval', EXPRESSION])


if __name__ == '__main__':
    unittest.main()
