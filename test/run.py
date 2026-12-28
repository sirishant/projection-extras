"""Exercise production callbacks with SDK MethodHook and simulated Android services."""
import json, os, subprocess, tempfile
from pathlib import Path
root = Path(__file__).resolve().parents[1]
src = root/'projection-extras'
manifest = json.loads((src/'mod.json').read_text())
assert manifest['hooks']['points']['androidauto.KeyListener.keyForService']=='observe'
assert manifest['conflicts'] == ['gen5w-button-mapper','tune-volume']
assert all(i['key']=='ptt' and i['when']=='settings.swap_voice=true' for i in manifest['input'])
sdk = Path(os.environ.get('HMGAPI_SOURCE',root.parent/'HMG-API'))/'core/runtime/java/hmgapi/hook'
if not (sdk/'MethodHook.java').is_file():
    raise SystemExit('Set HMGAPI_SOURCE to a checkout of HMG-API creta/2.0')
stubs = {
'android.app.Activity': 'public boolean focus=true; public boolean hasWindowFocus(){return focus;} public Object getSystemService(String n){return new android.media.AudioManager();} public android.content.Intent intent; public android.content.Intent getIntent(){return intent;}',
'android.os.HandlerThread': 'public HandlerThread(String n){} public void start(){} public Object getLooper(){return null;}',
'android.os.Handler': '''public Handler(Object o){} public void post(Runnable r){r.run();}
 public void postAtTime(Runnable r,long t){} public void removeCallbacks(Runnable r){}''',
'android.content.ComponentName':'',
'android.content.ServiceConnection': 'public void onServiceConnected(ComponentName n,android.os.IBinder b); public void onServiceDisconnected(ComponentName n);',
'android.os.IBinder': '''public static int calls; public boolean transact(int id, Parcel p,Parcel r,int f){
 assert id==1 && p.data.equals("3,0,");calls++;return true;}''',
'android.os.Parcel': '''String data=""; public static Parcel obtain(){return new Parcel();}
 public void writeInterfaceToken(String s){assert s.endsWith("IRemoteCarPlayService");}
 public void writeInt(int n){data+=n+",";} public void recycle(){} public void readException(){}''',
'android.media.AudioManager': '''public static int mode; public static final int MODE_NORMAL=0; public int getMode(){return mode;} public static int events;
 public void dispatchMediaKeyEvent(android.view.KeyEvent e){assert e.getKeyCode()==85 && e.getAction()==events%2;events++;}''',

'android.content.Context': '''public static final int BIND_AUTO_CREATE=1; public static final String AUDIO_SERVICE="audio";
 public Object getSystemService(String name){return new android.media.AudioManager();}
 public static ServiceConnection pending;
 public boolean bindService(Intent i,ServiceConnection c,int flags){pending=c;return true;}
 public void unbindService(ServiceConnection c){pending=null;}
 public Intent last; public int starts; public boolean fail;
 public void startActivity(Intent i){if(fail) throw new IllegalStateException(); last=i; starts++;}''',
'android.content.Intent': '''public static final int FLAG_ACTIVITY_NEW_TASK=0x10000000, FLAG_ACTIVITY_NO_ANIMATION=65536;
 long when=-1; public Intent putExtra(String key,long v){when=v;return this;}
 public long getLongExtra(String key,long d){return when;}
 public Intent(){} public Intent(String a){} public Intent setPackage(String p){return this;} public Intent setClassName(String p,String c){assert c.equals("com.google.android.projection.sink.ui.MainActivity");return this;}
 public Intent addFlags(int f){assert f==0x10010000;return this;}''',
'android.os.SystemClock': 'public static long now=5000; public static long uptimeMillis(){return now;}',
'android.view.ViewConfiguration': 'public static int getLongPressTimeout(){return 500;}',
'android.view.KeyEvent': '''public static final int KEYCODE_CALL=5, KEYCODE_MEDIA_PLAY_PAUSE=85, ACTION_DOWN=0,ACTION_UP=1;
 int action=1; public KeyEvent(int a,int k){this(k);action=a;} int key; long time;
 public KeyEvent(int k){key=k;time=android.os.SystemClock.now;}
 public long getEventTime(){return time;} public long getDownTime(){return time-120;}
 public int getKeyCode(){return key;} public int getAction(){return action;} public int getFlags(){return 0;}''',
'hmgapi.hook.LoadedApp': '''public String packageName,processName; public ClassLoader classLoader;
 public LoadedApp(String name){packageName=processName=name;}''',
'hmgapi.hook.ModEntry': '''public void zygoteInit(ModContext m){} public void appLoaded(ModContext m,LoadedApp a){}
 public void onEnabled(ModContext m,boolean enabled){}''',
'hmgapi.hook.ModContext': '''public boolean enabled(){return true;} boolean shortcut=true; java.util.Map<String,MethodHook> hooks=new java.util.HashMap<>();
 public void hook(ClassLoader cl,String name,MethodHook h){assert hooks.put(name,h)==null;}
 public String settingString(String k, String d){assert k.equals("phone_shortcut");return String.valueOf(shortcut);}
 String last; public void log(String s){last=s;} public void error(String s,Throwable t){}''',
'hmgapi.hook.Points': '''static android.content.Context ctx=new android.content.Context();
 public static boolean has(String key){return true;}
 static boolean available=true; static int aa,cp,phone,volume,mutes,source=116; static boolean failPhone;
 public android.content.Context context=ctx;
 public Points manager=this;
 public int currentMode(){return source;}
 public void handleKey(int action,int[] steps){if(action==7){assert steps.length==0;mutes++;return;} assert action==8 || action==9;volume+=(action==8?1:-1)*steps[0];}
 public static java.lang.reflect.Field field(ClassLoader cl,String k)throws Exception{return Points.class.getField(k.substring(k.lastIndexOf('.')+1));}
 public static java.lang.reflect.Method method(ClassLoader cl,String k)throws Exception{return k.endsWith(".currentMode")?
 Points.class.getMethod("currentMode"):Points.class.getMethod("handleKey",int.class,int[].class);}
 public static Object get(ClassLoader cl,String key,Object o){
 if(key.endsWith(".classLoader"))return Points.class.getClassLoader();
 if(key.endsWith(".modeState"))return o;
 if(key.endsWith(".context"))return ctx;
 throw new AssertionError(key);}
 public static Object call(ClassLoader cl,String key,Object o,Object... a){
 if(key.endsWith(".getModeInfo")){assert (int)a[0]==0x74;return o;}
 if(key.endsWith(".isAvailable"))return available;
 if(key.endsWith(".startNaviView"))aa++;
 else if(key.endsWith(".displayPhone")){if(failPhone)throw new IllegalStateException();phone++;}
 else if(key.endsWith(".requestUi")){assert a[0].equals("maps:");cp++;}
 else throw new AssertionError(key);return null;}'''
}
with tempfile.TemporaryDirectory() as work:
    files = [*src.rglob('*.java'),sdk/'MethodHook.java',root/'test/Replay.java',root/'test/KnobTest.java']
    for name,body in stubs.items():
        package,_,cls=name.rpartition('.')
        f=Path(work)/(cls+'.java')
        kind='interface' if cls=='ServiceConnection' else 'class'
        if cls=='Activity': cls+=' extends android.content.Context'
        if cls=='Points': cls+=' extends android.app.Activity'
        f.write_text(f'package {package}; public {kind} {cls} {{ {body} }}')
        files.append(f)
    subprocess.run(['javac','--release','8','-Xlint:-options','-d',work,*files],check=True)
    subprocess.run(['java','-ea','-cp',work,'hmgapi.mods.projextras.KnobTest'],check=True)
    subprocess.run(['java','-ea','-cp',work,'hmgapi.hook.Replay',*manifest['hooks']['points']],check=True)
