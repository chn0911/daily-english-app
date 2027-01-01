"""Validate cue counts from locally authorized lesson ZIPs; no exact timing claim."""
import pathlib, subprocess, sys, tempfile, zipfile
jdk=pathlib.Path(sys.argv[1]).resolve()
base=pathlib.Path(sys.argv[2]).resolve()
with tempfile.TemporaryDirectory() as td:
    p=pathlib.Path(td)
    subprocess.run([str(jdk/'bin/javac'),'-d',td,'app/src/main/java/com/chn0911/dailyenglish/AudioSilence.java','tests/AudioSilenceCountCheck.java'],check=True)
    tested=0
    for f in sorted(base.glob('*.zip')):
       with zipfile.ZipFile(f) as z:
        for n in z.namelist():
            if not n.endswith(('_Dialogue.mp3','_Slow_Shadowing.mp3')): continue
            raw=p/'audio.pcm'
            subprocess.run(['ffmpeg','-y','-v','error','-i','pipe:0','-f','s16le','-ac','1','-ar','24000',str(raw)],input=z.read(n),check=True)
            print(n,flush=True)
            subprocess.run([str(jdk/'bin/java'),'-cp',td,'com.chn0911.dailyenglish.AudioSilenceCountCheck',str(raw),'10' if 'Shadowing' in n else '16'],check=True)
            tested+=1
    assert tested>0,'No audio fixtures found'
    print('Verified',tested,'legacy MP3 files')
