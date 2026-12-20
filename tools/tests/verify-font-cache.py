#!/usr/bin/env python3
from pathlib import Path
import subprocess,tempfile
repo=Path(__file__).resolve().parents[2]
with tempfile.TemporaryDirectory(prefix='novacode-font-cache-classes-') as directory:
    subprocess.run(['javac','--release','17','-d',directory,
                    str(repo/'shared/ui/java/com/novacode/ai/shared/FontCacheInvalidator.java'),
                    str(repo/'tools/tests/font-cache/FontCacheInvalidatorCheck.java')],check=True)
    subprocess.run(['java','-cp',directory,'com.novacode.ai.shared.FontCacheInvalidatorCheck'],check=True)
