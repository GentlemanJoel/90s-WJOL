import sys, importlib, os, json, time
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE); sys.path.insert(0, os.path.join(HERE, 'models'))
from export import export_model
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, 'out')
names = sys.argv[2:] or ['korvan']
for n in names:
    t = time.time()
    m = importlib.import_module(n)
    c, spec = m.build()
    export_model(c, spec, OUT, **getattr(m, 'EXPORT', {}))
    print(n, 'done in %.1fs' % (time.time() - t))
