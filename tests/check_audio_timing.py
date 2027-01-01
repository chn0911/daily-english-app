"""Offline test against exact synthesis boundaries. Pass JDK and daily-english paths."""
import glob, json, os, pathlib, subprocess, tempfile, sys
jdk=pathlib.Path(sys.argv[1]).resolve()
base=pathlib.Path(sys.argv[2]).resolve()
with tempfile.TemporaryDirectory() as td:
    p=pathlib.Path(td)
    subprocess.run([str(jdk/'bin/javac'),'-d',td,'app/src/main/java/com/chn0911/dailyenglish/AudioSilence.java','tests/AudioSilenceCheck.java'],check=True)
    tested=0
    for f in sorted(base.glob('units/2027-01-0[12]/*/*.mp3')):
        timing=f.with_name(f.stem+'-timing.json')
        if not timing.exists(): continue
        data=json.loads(timing.read_text())
        meta=p/'metadata.tsv'
        meta.write_text('\n'.join(str(round((.15+x['start'])*1000))+'\t'+str(round((.15+x['start']+x['duration'])*1000))+'\t'+x['text'] for x in data))
        raw=p/'audio.pcm'
        subprocess.run(['ffmpeg','-y','-v','error','-i',str(f),'-f','s16le','-ac','1','-ar','24000',str(raw)],check=True)
        print(f.name,flush=True)
        subprocess.run([str(jdk/'bin/java'),'-cp',td,'com.chn0911.dailyenglish.AudioSilenceCheck',str(raw),str(meta),str('Shadowing' in f.name).lower()],check=True)
        tested+=1
    assert tested>0,'No timestamp fixtures found'
    print('Verified',tested,'real MP3 files')
