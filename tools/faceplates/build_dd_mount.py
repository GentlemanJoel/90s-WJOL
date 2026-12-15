"""Makes the empty double-DIN mount picture (headunit_dd_mount.webp, 2172 x 1158) from the single-DIN one:
the left/right rails repeat every 62 px, so seven periods of a plain band are inserted below row 362.
usage: build_dd_mount.py path/to/headunit_k_mount.webp out.webp"""
import sys
import numpy as np
from PIL import Image
old = np.asarray(Image.open(sys.argv[1]).convert('RGB'))
band = old[300:362]
new = np.concatenate([old[:362]] + [band] * 7 + [old[362:]], axis=0)
Image.fromarray(new).save(sys.argv[2], quality=90, method=6)
print(old.shape, '->', new.shape)
