import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from rig import *
out=sys.argv[1]; which=sys.argv[2]
reset(); M=materials()
if which=='34': camera(M); studio(); shoot((-17,-38,19),(0,-1,3.0),lens=85,res=(900,680),samples=24,out=out)
if which=='back': camera(M); studio(True); shoot((14,38,16),(0,0,3.0),lens=85,res=(900,680),samples=24,out=out)
