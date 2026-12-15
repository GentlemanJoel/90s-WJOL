"""Downloads the typefaces the faceplate art uses (OFL, from the @fontsource npm packages) and converts them to
TrueType files in ./ttf, named like  orbitron-700.ttf  and  orbitron-ext-700.ttf  (the latin-ext subset).
Needs node/npm and fontTools (pip install fonttools). Uses the plain .woff files, so brotli is not needed."""
import glob, os, re, subprocess, sys
from fontTools.ttLib import TTFont

here = os.path.dirname(os.path.abspath(__file__))
subprocess.check_call(['npm', 'install', '--no-audit', '--no-fund'], cwd=here)
out = os.path.join(here, 'ttf')
os.makedirs(out, exist_ok=True)
n = 0
for path in glob.glob(os.path.join(here, 'node_modules', '@fontsource', '*', 'files', '*-normal.woff')):
    m = re.match(r'(.+)-(latin|latin-ext)-(\d+)-normal\.woff$', os.path.basename(path))
    if not m:
        continue
    family, subset, weight = m.groups()
    name = '%s%s-%s.ttf' % (family, '-ext' if subset == 'latin-ext' else '', weight)
    f = TTFont(path)
    f.flavor = None
    f.save(os.path.join(out, name))
    n += 1
print('wrote', n, 'fonts to', out)
