#!/usr/bin/env python3
"""Models MissionRepository.refreshConflicts at 5 and 500 daily missions: overlaps found and the per-overlap lookups the old code made."""
import random,time
random.seed(1)
for M in (5,500):
    iv=[]
    for m in range(M):
        start=random.randrange(6*60,22*60)  # minutes, waking hours
        for d in range(7): iv.append((f'{m}-{d}', (d*1440+start)*60000, (d*1440+start+30)*60000))
    s=time.perf_counter()
    open_=[];out=[]
    for n in sorted(iv,key=lambda x:(x[1],-x[2],x[0])):
        open_=[o for o in open_ if o[2]>n[1]]
        for e in open_: out.append((e[0],n[0]))
        open_.append(n)
    t1=time.perf_counter()-s
    # the .first{} lookups: 2 linear scans of considered per conflict
    s=time.perf_counter()
    for a,b in out:
        next(x for x in iv if x[0]==a); next(x for x in iv if x[0]==b)
    t2=time.perf_counter()-s
    print(f'missions={M} intervals={len(iv)} conflicts={len(out)} detect={t1*1000:.1f}ms first-lookups={t2*1000:.0f}ms settings.get calls={2*len(out)}')
