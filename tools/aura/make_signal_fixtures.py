#!/usr/bin/env python3
"""Generate original, quiet PCM/FLAC fixture media for instrumentation. Not an application dependency."""
from pathlib import Path
import wave, math, subprocess, struct
here=Path(__file__).resolve().parents[2]
folder=here/'app/src/androidTest/assets/aura'
folder.mkdir(parents=True,exist_ok=True)
for label, fs, ch, width in [('stereo16',48000,2,2),('hires24',192000,2,3),('surround',48000,6,3)]:
    wavefile=folder/(label+'.wav')
    with wave.open(str(wavefile),'wb') as f:
        f.setparams((ch,width,fs,0,'NONE','not compressed'))
        # Very quiet, equal channel lengths, unique tones show order; silence the start/end cleanly.
        length=fs//2
        raw=bytearray()
        for t in range(length):
            env=min(1, t/(fs*.01), (length-1-t)/(fs*.01))
            for c in range(ch):
                sample=round((1<<(width*8-1))*.006*env*math.sin(2*math.pi*(211+c*57)*t/fs))
                raw+=sample.to_bytes(width,'little',signed=True)
        f.writeframes(raw)
    if label!='stereo16':
        subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y','-i',str(wavefile),'-map_metadata','-1','-c:a','flac',str(folder/(label+'.flac'))],check=True)
        wavefile.unlink()
