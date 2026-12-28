package hmgapi.hook;

import android.view.KeyEvent;
import static android.os.SystemClock.now;
import hmgapi.mods.projextras.Projection;
import hmgapi.hook.MethodHook.Param;
import java.util.*;

public class Replay {
    static ModContext m=new ModContext();
    static Object target=new Points();
    static String newIntent="androidauto.MainActivity.newIntent", panel="framework.ModeKeyDispatcher.broadcastKey", shortcut="framework.ModeKeyDispatcher.requestShortcut",
        map="com.hkmc.intent.action.MAP_SHORTCUT", call="androidauto.KeyListener.keyForService",
        spec="androidauto.Util.specStep", all="androidauto.KeyListener.allKeyForService",
        up="androidauto.MainActivity.keyUp", resume="androidauto.MainActivity.resume",
        cp="carplay.DipoActivity.dispatchKeyEvent";
    static Param begin(String name,Object... args)throws Throwable{
        Param p=new Param(null,target,args);
        m.hooks.get(name).beforeHookedMethod(p);
        return p;
    }
    static Param end(String name,Param p)throws Throwable{
        m.hooks.get(name).afterHookedMethod(p);
        return p;
    }
    static Param fire(String name,Object... args)throws Throwable{return end(name,begin(name,args));}
    static boolean press(int k,int duration,int flags,boolean handled,String action)throws Throwable{
        fire(panel,0,k,0,3,0,false);
        now+=duration;
        Param p=begin(panel,1,k,flags,3,0,handled);
        assert !p.returnEarly;
        assert !fire(shortcut,map,2,4).returnEarly;
        boolean intercepted=fire(shortcut,action,2,3).returnEarly;
        if(action.equals(map)) assert !fire(shortcut,map,2,3).returnEarly;
        end(panel,p);
        return intercepted;
    }
    static void pair()throws Throwable{
        now+=100;
        fire(all,0,0,0,260,0,0,0,false);
        now+=120;
        fire(all,1,0,0,260,0,0,0,false);
    }
    static int step(int n)throws Throwable{
        Param p=begin(spec);p.setResult(n);
        return (Integer)end(spec,p).getResult();
    }
    // Model the stock foreground, Bluetooth and camera guards before the spec query.
    static boolean tel(int action,int bt)throws Throwable{
        return tel(action,bt,true,false,0,false);
    }
    static boolean tel(int action,int bt,boolean foreground,boolean camera,int flags,boolean handled)throws Throwable{
        Param p=begin(call,action,flags,0,5,0,0,0,handled);
        boolean sent=foreground && bt==0 && !camera && step(110)<31;
        assert !end(call,p).returnEarly && step(110)==110;
        return sent;
    }
    static void testPhone() throws Throwable {
        String key="carplay.DipoService.callKey", notice="carplay.DipoService.noCallMessage";
        assert !fire(notice).returnEarly;
        for(int flags:new int[]{32,128,256,0x4000}){
            Param p=begin(key,target,1,flags);
            assert !fire(notice).returnEarly;
            assert !end(key,p).returnEarly;
        }
        Param p=begin(key,target,0,0);
        assert !fire(notice).returnEarly;
        end(key,p);
        // Native call branch (no notification) must leave no request behind.
        assert !fire(key,target,1,0).returnEarly && !fire(notice).returnEarly;
        p=begin(key,new Object(),1,0);
        assert !fire(notice).returnEarly;
        end(key,p);
        m.shortcut=false;
        p=begin(key,target,1,0);assert !fire(notice).returnEarly;end(key,p);
        m.shortcut=true;
        Points.failPhone=true;
        p=begin(key,target,1,0);assert !fire(notice).returnEarly;end(key,p);
        Points.failPhone=false;
        p=begin(key,target,1,0);
        assert fire(notice).returnEarly && !fire(notice).returnEarly;
        assert !end(key,p).returnEarly && Points.phone==1;
        p=begin(key,target,1,0);
        fire("carplay.CarPlayService.sessionFinalized");
        assert !fire(notice).returnEarly && Points.phone==1;
        end(key,p);
    }
    static void testKnob() throws Throwable {
        fire("framework.ModeKeyDispatcher.interceptKey");
        String dispatch="framework.ModeKeyListeners.dispatch";
        for(int key=0;key<=400;key++)if(key!=223 && key!=224 && key!=243)
            assert !fire(dispatch,116,0,0,3,key,0,0,0,false).returnEarly;
        for(int source:new int[]{116,115}){
            Points.source=source;
            assert fire(dispatch,source,0,0,8,223,0,0,2,false).returnEarly;
            assert fire(dispatch,source,1,0,8,223,0,0,0,false).returnEarly;
            for(int duration:new int[]{170,180,200,210,210,180}) {
                int prior=Points.mutes;
                assert fire(dispatch,source,0,0,3,243,0,0,0,false).returnEarly;
                assert Points.mutes==prior;
                now+=duration;
                assert fire(dispatch,source,1,0,3,243,0,0,0,false).returnEarly;
                assert !fire(dispatch,source,1,0,3,243,0,0,0,false).returnEarly;
                assert Points.mutes==prior+1;
            }
            for(int j=0;j<8;j++){
                fire(dispatch,source,0,0,j==0?5:3,243,0,0,0,j==1);
                if(j==2) fire(dispatch,source,0,128,3,243,0,0,1,false);
                if(j==3) Points.source=1;
                now+=j==4?500:130;
                fire(dispatch,j==5?1:source,1,j==6?32:0,3,243,0,0,0,j==7);
                Points.source=source;
            }
        }
        assert Points.volume==4 && Points.mutes==12 && android.media.AudioManager.events==0;
        assert android.os.IBinder.calls==0 && android.content.Context.pending==null;
        assert !fire(dispatch,1,0,0,3,243,0,0,0,false).returnEarly;
        // Log 78: all-key DOWN and UP, mode-specific UP only. Replay
        // the earlier 14 timings as well, including duplicate releases.
        int events=0;
        for(int duration : new int[]{134,161,140,135,150,180,191,280,140,
                    140,150,160,140,140,140,130,180,330,200,160,180,160,140}) {
            fire(all,0,0,3,243,0,0,0,false);
            now+=duration;
            fire(all,1,0,3,243,0,0,0,false);
            assert !fire(dispatch,116,1,0,3,243,0,0,0,false).returnEarly;
            assert !fire(call,1,0,3,243,0,0,0,false).returnEarly;
            assert !fire(call,1,0,3,243,0,0,0,false).returnEarly;
            assert android.media.AudioManager.events==events;
        }
        for(int j=0;j<10;j++){
            android.media.AudioManager.mode=j==0?2:0;
            if(j!=1) fire(all,0,0,j==7?5:3,243,0,0,0,j==8);
            if(j==4) fire(all,0,0,3,243,0,0,1,false);
            now+=j==2?500:130;
            fire(all,1,j==3?32:0,3,243,0,0,0,j==6);
            if(j==9) fire("androidauto.ReceiverService.disconnected");
            assert !fire(call,1,0,3,243,0,0,0,j==5).returnEarly;
        }
        assert android.media.AudioManager.events==events;
        assert Points.mutes==12;
        fire("androidauto.SensorSource.init");
        System.out.println("PASS 12 paired taps -> 12 stock mute requests, 16 invalid pairs suppressed, 23 release-only AA events and 10 all-key cases left alone");
    }
    public static void main(String[] args)throws Throwable{
        Projection mod=new Projection();
        mod.zygoteInit(m);
        String loader="framework.HkmcLoader.automotiveService";
        Param p=begin(loader);p.setResult(target);end(loader,p);
        mod.appLoaded(m,new LoadedApp("com.google.android.projection.sink"));
        mod.appLoaded(m,new LoadedApp("com.daudio.app.dipo"));
        assert m.hooks.keySet().equals(new HashSet<>(Arrays.asList(args)));
        for(String event:new String[]{"connect","cancelConnection","disconnect"}) {
            assert !fire("framework.PhoneProjectionService."+event,1,"sensitive","private",1).returnEarly;
            assert m.last.equals("Stock projection "+event+" type=1 transport=1");
        }
        assert !fire("framework.PhoneProjectionService.connectFromBluetooth","sensitive","private").returnEarly;
        assert m.last.equals("Stock projection connectFromBluetooth");
        for(String event:new String[]{"onWirelessConnected","onWirelessDisconnected"}) {
            assert !fire("framework.PhoneProjectionService."+event,2,"sensitive").returnEarly;
            assert m.last.equals("Stock projection "+event+" type=2");
        }
        assert !fire("carplay.CarPlayService.disconnect").returnEarly;
        assert m.last.equals("Stock projection CarPlay service disconnect");
        fire("androidauto.ReceiverService.onCreate");
        assert !tel(1,0);
        fire("androidauto.SensorSource.init");
        assert !fire(cp,new KeyEvent(260)).returnEarly;
        fire("carplay.CarPlayService.sessionStarted");
        for(int k=0;k<=400;k++)if(k!=260){
            assert !press(k,120,0,false,map);
            assert !fire(up,k,new KeyEvent(k)).returnEarly;
            assert !fire(cp,new KeyEvent(k)).returnEarly;
            if(k!=5){
                p=begin(call,1,0,0,k,0,0,0,false);
                assert step(110)==110 && !end(call,p).returnEarly;
            }
        }
        assert Points.ctx.starts==0 && Points.aa==0 && Points.cp==0;
        assert fire(cp,new KeyEvent(260)).returnEarly && Points.cp==1;
        testPhone();testKnob();
        assert !fire(cp,new KeyEvent(260)).returnEarly;
        assert !fire(shortcut,map,2,3).returnEarly;
        assert !press(260,120,0,false,"com.hkmc.intent.action.NAV_SHORTCUT");
        assert !fire(shortcut,map,2,3).returnEarly;
        fire(panel,0,260,0,3,0,false);
        fire(panel,0,260,0,3,1,false);
        p=begin(panel,1,260,0,3,0,false);
        assert !fire(shortcut,map,2,3).returnEarly;
        end(panel,p);
        assert !press(260,500,0,false,map);
        for(int flag:new int[]{32,128,256,0x4000})assert !press(260,100,flag,false,map);
        assert !press(260,120,0,true,map);
        Points.available=false;
        assert !press(260,120,0,false,map);
        Points.available=true;
        pair(); Points.ctx.fail=true;
        assert !press(260,120,0,false,map);
        now+=500;fire(resume);assert Points.aa==0;
        Points.ctx.fail=false;
        assert press(260,120,0,false,map) && Points.ctx.starts==1;
        fire(newIntent,Points.ctx.last);fire(resume);assert Points.aa==0; // launch alone is insufficient
        pair();assert fire(up,260,new KeyEvent(260)).returnEarly;fire(resume);
        assert Points.aa==1;
        pair();KeyEvent release=new KeyEvent(260);
        assert press(260,120,0,false,map);
        fire(newIntent,Points.ctx.last);now+=250;fire(resume);
        assert fire(up,260,release).returnEarly;fire(resume);assert Points.aa==2;
        pair();assert press(260,120,0,false,map);
        fire(newIntent,Points.ctx.last);now+=2001;fire(resume);assert Points.aa==2;
        pair();assert press(260,120,0,false,map);
        ((Points)target).intent=Points.ctx.last;fire(resume);assert Points.aa==3; // first launch
        pair();fire(resume);assert Points.aa==3; // stale activity intent
        fire(all,0,0x4000,0,260,0,0,0,false);now+=100;fire(all,1,0x4000,0,260,0,0,0,false);
        assert press(260,120,0,false,map);fire(newIntent,Points.ctx.last);fire(resume);
        assert Points.aa==3;
        pair();assert press(260,120,0,false,map);fire(newIntent,Points.ctx.last);
        fire(newIntent,new android.content.Intent());fire(resume);assert Points.aa==3;
        fire("carplay.CarPlayService.sessionStarted");
        pair();assert press(260,120,0,false,map);fire(newIntent,Points.ctx.last);
        mod.onEnabled(m,false);mod.onEnabled(m,true);fire(resume);assert Points.aa==3;
        now+=100;
        assert fire(up,260,new KeyEvent(260)).returnEarly && Points.aa==4;
        assert fire(cp,new KeyEvent(260)).returnEarly && Points.cp==2;
        assert !tel(1,0,false,false,0,false) && !tel(1,0,true,true,0,false);
        assert !tel(1,0,true,false,0x4000,false) && !tel(1,0,true,false,0,true);
        for(int bt:new int[]{1,2,3,4,-1})assert !tel(1,bt);
        for(long[] times:new long[][]{{41241240,41241450},{41244320,41244440}}){
            now=times[0];assert !tel(0,1);
            now=times[1];assert !tel(1,1);
        }
        assert !tel(1,-1) && tel(1,0);
        m.shortcut=false;assert !tel(1,0);m.shortcut=true;
        p=begin(call,1,0,0,5,0,0,0,false);
        assert step(105)==105;end(call,p);
        fire(resume);
        pair();fire("androidauto.ReceiverService.disconnected");fire(resume);
        assert !tel(1,0) && Points.aa==4 && !fire(up,260,new KeyEvent(260)).returnEarly;
        System.out.println("PASS 26 callbacks including 7 read-only projection observers, TUNE mute on AA and CarPlay, 400 non-MAP keys, MAP routing, resume races, CarPlay, stock CALL model");
    }
}
