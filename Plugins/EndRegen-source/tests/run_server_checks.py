"""Disposable loopback-only server; uses existing verified Paper dependency tree."""
from pathlib import Path
import subprocess, shutil, sys
ROOT = Path(__file__).resolve().parents[3]
TEST_SOURCES = Path(__file__).resolve().parent
BASE = ROOT/'test/pikmin-build'
SERVER = ROOT/'test/plan-26.3'
SERVER.mkdir(parents=True, exist_ok=True)
(SERVER/'plugins').mkdir(exist_ok=True)
(SERVER/'eula.txt').write_text('eula=true\n')
if not (SERVER/'server.properties').exists():
    (SERVER/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25581\nonline-mode=false\nlevel-name=plan-test\nlevel-seed=424242\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nmax-tick-time=120000\nallow-flight=true\n')
deps = sorted(set(BASE.glob('*.jar')) | set((BASE/'libraries').rglob('*.jar')) | set((BASE/'versions').rglob('*.jar')))
deps = [p for p in deps if not p.name.startswith('mojang_')]
cp = ';'.join(str(p.resolve()) for p in deps)
if len(sys.argv)>1 and sys.argv[1] in ('build-checks','build-discord-stub'):
    stub=sys.argv[1]=='build-discord-stub'
    output=SERVER/('discord-stub-classes' if stub else 'checks-classes')
    output.mkdir(exist_ok=True)
    source=TEST_SOURCES/('discord-stub' if stub else 'server')
    sources=list(source.rglob('*.java'))
    args=['--release','25','-encoding','UTF-8','-proc:none','-classpath',cp,'-d',str(output),*map(str,sources)]
    argfile=SERVER/'javac.args'
    argfile.write_text('\n'.join('"'+s.replace('\\','/')+'"' for s in args))
    subprocess.run(['javac','@'+str(argfile)],check=True)
    shutil.copy2(source/'plugin.yml',output/'plugin.yml')
    subprocess.run(['jar','cf',str(SERVER/('plugins/DiscordSRVStub.jar' if stub else 'plugins/PlanChecks.jar')),'-C',str(output),'.'],check=True)
else:
    mode=sys.argv[1] if len(sys.argv)>1 else 'normal'
    if mode not in ('normal','discovery','controls','probe','crash','recovery','discord','drops','messages'):
        raise SystemExit('Choose build-checks, build-discord-stub, normal, discovery, controls, probe, crash, recovery, discord, drops or messages')
    (SERVER/'plugins/check-mode.txt').write_text(mode+'\n')
    for name,filename in [('SpawnGuard','SpawnGuard-1.5.1.jar'),('PlaceableDecor','PlaceableDecor-1.2.0.jar'),('EndRegen','EndRegen-1.1.0.jar')]:
        jar=ROOT/'Releases/Plugins/current'/filename
        if not jar.exists():jar=ROOT/'Plugins'/f'{name}-source/target'/filename
        shutil.copy2(jar,SERVER/'plugins'/f'{name}.jar')
    shutil.copy2(ROOT/'Plugins/1.21.10 Plugins/Drop Head 2.0.0 (1.14-1.21.1).jar',SERVER/'plugins/DropHead.jar')
    if not (SERVER/'plugins/PlanChecks.jar').exists():raise SystemExit('Run build-checks first')
    config=SERVER/'plugins/EndRegen/config.yml'
    if not config.exists():
        config.parent.mkdir(parents=True,exist_ok=True)
        props=(SERVER/'server.properties').read_text()
        level=next(line.split('=',1)[1] for line in props.splitlines() if line.startswith('level-name='))
        config.write_text((ROOT/'Plugins/EndRegen-source/src/main/resources/config.yml').read_text(encoding='utf-8').replace('world: world_the_end','world: '+level+'_the_end').replace('enabled: true','enabled: false').replace('min-tps: 17','min-tps: 0'),encoding='utf-8')
    if mode!='discord':(SERVER/'plugins/DiscordSRVStub.jar').unlink(missing_ok=True)
    for folder in ('libraries','versions','cache'):
        shutil.copytree(BASE/folder, SERVER/folder, dirs_exist_ok=True)
    argfile=SERVER/'java.args'
    argfile.write_text('-Xms512M\n-Xmx2G\n-Dcom.mojang.eula.agree=true\n-jar\n"'+str(ROOT/'Plugins/paper-26.3-145.jar').replace('\\','/')+'"\n--nogui\n')
    with (SERVER/'console.log').open('w') as log:
        p=subprocess.Popen(['java','@'+str(argfile)],cwd=SERVER,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,text=True)
        (SERVER/'pid.txt').write_text(str(p.pid))
        try:
            p.wait(timeout=600)
        except subprocess.TimeoutExpired:
            p.stdin.write('stop\n'); p.stdin.flush(); p.wait(timeout=60)
            raise
    sys.exit(p.returncode)
