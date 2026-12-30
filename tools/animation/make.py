import sys, importlib, pkgutil, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import kit
from kit import build
for m in sorted(x.name for x in pkgutil.iter_modules(kit.__path__) if x.name.startswith("ex_")): importlib.import_module("kit." + m)
from kit import reach
build.FIT = reach.fit
if __name__ == "__main__":  build.main([a for a in sys.argv[1:]] or None)
