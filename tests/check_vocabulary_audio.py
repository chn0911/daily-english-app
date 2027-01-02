#!/usr/bin/env python3
"""Check actual MP3 PCM at the Android wordbook's guarded seek/stop boundaries.

The renderer promises quiet padding around isolated word and example audio.
This confirms the desktop decoder's boundaries, not handset MediaPlayer behavior.
Usage: python3 tests/check_vocabulary_audio.py /path/to/vocabulary/archive
"""
import array
import json
import math
from pathlib import Path
import subprocess
import sys

RATE = 24000

def rms(samples):
    return math.sqrt(sum(x*x for x in samples)/max(1,len(samples)))

def check(file):
    doc=json.loads(file.read_text())
    mp3=file.with_suffix(".mp3")
    raw=subprocess.check_output(["ffmpeg","-v","error","-i",str(mp3),"-f","s16le","-ac","1","-ar",str(RATE),"-"])
    pcm=array.array("h",raw)
    if sys.byteorder!="little":
        pcm.byteswap()
    assert len(doc["entries"])==20
    def samples(start,end):
        return pcm[max(0,round(start*RATE/1000)):min(len(pcm),round(end*RATE/1000))]
    for entry in doc["entries"]:
        start=max(0,entry["start_ms"]-80)
        word_stop=entry["word_end_ms"]-50
        example_start=entry["word_end_ms"]
        example_stop=entry["end_ms"]-100
        assert start<word_stop<example_start<example_stop
        for boundary in (start,word_stop,example_start,example_stop):
            window=samples(boundary-25,boundary+25)
            assert len(window)>=round(RATE*.04),(file.name,entry["word"],boundary,"short window")
            assert rms(window)<100 and max(map(abs,window))<600,(file.name,entry["word"],boundary,rms(window),max(map(abs,window)))
        assert rms(samples(start,word_stop))>100,(file.name,entry["word"],"silent headword")
        assert rms(samples(example_start,example_stop))>100,(file.name,entry["word"],"silent example")
    return len(doc["entries"])

if __name__=="__main__":
    files=sorted(Path(sys.argv[1]).rglob("*_Vocabulary.json"))
    assert files,"no vocabulary audio manifests"
    count=sum(check(file) for file in files)
    print(f"{len(files)} actual MP3 wordbooks: {count} headwords/examples and {count*4} guarded silent boundaries passed.")
