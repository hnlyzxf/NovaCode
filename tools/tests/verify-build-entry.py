#!/usr/bin/env python3
from pathlib import Path
import os
import shlex
import shutil
import subprocess
import sys
import tempfile

R = Path(__file__).resolve().parents[2]
with tempfile.TemporaryDirectory(prefix='novacode-entry-') as tmp:
    p = Path(tmp)
    (p / 'tools').mkdir()
    (p / 'bin').mkdir()
    shutil.copyfile(R / 'novacode', p / 'novacode')
    shutil.copyfile(R / 'tools/novacode', p / 'tools/novacode')
    for script in (p / 'novacode', p / 'tools/novacode'):
        script.chmod(0o755)
    (p / 'gradlew').write_text('#!/bin/sh\nprintf "%s\\n" "$@"\n', newline='\n')
    (p / 'gradlew').chmod(0o755)
    python_command = shlex.quote(Path(sys.executable).as_posix())
    (p / 'bin/python3').write_text('#!/bin/sh\nexec ' + python_command + ' "$@"\n', newline='\n')
    (p / 'bin/python3').chmod(0o755)
    env = os.environ.copy()
    env.pop('NOVACODE_ONLINE', None)
    env['PATH'] = str(p / 'bin') + os.pathsep + env.get('PATH', '')
    shell_repo = subprocess.check_output(
        ['bash', '-c', 'cd -- "$1" && pwd', 'bash', p.as_posix()], text=True, env=env,
    ).strip()

    def run(entry, *arguments, environ=None):
        return subprocess.check_output(
            ['bash', (p / entry).as_posix(), *arguments],
            text=True, cwd=tempfile.gettempdir(), env=env if environ is None else environ,
        ).splitlines()

    for entry in ('novacode', 'tools/novacode'):
        for action in ('build', 'lint'):
            for target in ('gui', 'novacode', 'all'):
                output = run(entry, action, target)
                variant = 'lintDebug' if action == 'lint' else 'assembleRelease'
                assert [arg for arg in output if arg.startswith(':apps:')] == [f':apps:android:{variant}']
                assert '--offline' in output and 'clean' not in output
                if action == 'lint':
                    assert ':runtime:noroot:lintDebug' in output and ':runtime:root:lintDebug' in output
        assert ':apps:android:assembleRelease' in run(entry, 'build')
        invalid = subprocess.run(
            ['bash', (p / entry).as_posix(), 'build', 'root'], capture_output=True, env=env,
        )
        assert invalid.returncode == 2
    print('PASS root and tools entries, gui/novacode/all targets, offline dispatch and invalid targets')

    for entry in ('novacode', 'tools/novacode'):
        online_env = dict(env, NOVACODE_ONLINE='1')
        assert '--offline' not in run(entry, 'build', 'gui', environ=online_env)
        for pattern in (None, '*QueueAgentsInteractionTest*'):
            output = run(entry, 'test-ui', *([pattern] if pattern else []))
            assert output[output.index('-p') + 1] == shell_repo
            assert output[output.index('-I') + 1] == shell_repo + '/tools/tests/ui/compose/compose-tests.gradle'
            assert output[output.index('--tests') + 1] == (pattern or 'com.novacode.ai.ui.*')
            assert ':apps:android:testDebugUnitTest' in output and '--offline' in output
            assert not any('assemble' in arg or 'install' in arg for arg in output)
        invalid = subprocess.run(
            ['bash', (p / entry).as_posix(), 'test-ui', 'one', 'two'],
            capture_output=True, text=True, env=env,
        )
        assert invalid.returncode == 2 and 'Usage: novacode test-ui' in invalid.stderr
    print('PASS online mode, Compose test patterns, cwd independence and argument validation')

    (p / 'tools/verify.py').write_text('import sys\nsys.stdout.write("\\n".join(sys.argv[1:]))\n', newline='\n')
    (p / 'tools/assets.py').write_text('import sys\nsys.stdout.write("\\n".join(sys.argv[1:]))\n', newline='\n')
    for entry in ('novacode', 'tools/novacode'):
        for arguments in ([], ['--static']):
            assert run(entry, 'verify', *arguments) == arguments
        assert run(entry, 'assets') == ['check']
        assert run(entry, 'assets', 'record') == ['record']
        assert run(entry, 'git', '--version')[0].startswith('git version ')
    print('PASS verify, assets and Git forwarding without invoking Gradle')
