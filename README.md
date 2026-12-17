# Projection Extras 2.0.0-creta.3

For SU2IEV India 260902 and the companion local HMG-API 2.0.0-alpha.16 build. The mod uses declared hooks and the standard HMG-API voice bindings. It adds no APK, polling loop or network service.

* Tap voice for the phone assistant and hold for the car assistant. The swap also applies when disconnected. Switch off Swap voice press and hold to restore the original gestures. HMG-API can send a short press to dismiss an already open phone assistant.
* Short MAP requests maps in Android Auto or foreground CarPlay. From a car screen a paired MAP release can open available AA. The launch intent and a short service key release must match within 300 ms. The request is consumed once and expires after two seconds. A late or absent key event may leave AA on its previous screen. Synthetic MAP pairs indistinguishable from the stock sequence may also trigger the shortcut.
* No CALL binding. Android Auto's idle phone shortcut lets the stock CALL callback see spec 30 instead of 110 when it queries that value after its call, foreground and camera checks. The system property stays unchanged. With CarPlay connected on a car screen, a short CALL release requests stock displayPhone() in place of the no-call notification. Foreground CarPlay keeps native phone handling. Turn off Phone shortcuts for stock handling throughout. Both paths depend on correct call state from the car.
* TUNE turns change volume during AA or CarPlay playback. Tap under 500 ms for play/pause. Controls already handled by the car keep priority. A handler thread keeps media and volume work outside the dispatcher lock. Playback requests use AudioManager for AA and the stock remote CarPlay service for CarPlay.
* NAV and MEDIA stay with ccNC. Both star buttons retain their existing assignments.

## Status

Experimental source for the Creta Electric India 260902. The combined mod has passed off-car simulation. Actual key timing, phone behaviour and Android class loading still need vehicle verification. The module incorporates the TUNE controls from Tune Volume 0.3.0 and adapts the earlier Projection Extras shortcuts to HMG-API 2.0.

Use the companion [HMG-API Creta branch](https://github.com/sirishant/HMG-API/tree/creta/2.0) for the additional hook points. The version floor refers to this fork. Remove Button Mapper and Tune Volume before enabling Projection Extras. Voice bindings can still be published when the engine blocks competing hooks. Reconnect the phone if the session changed while this mod was disabled.

## Development

Use Python 3 and a JDK with Java 8 compatibility. Set `HMGAPI_SOURCE` to the root of the companion checkout. The tests use its MethodHook source with simulated Android services.

```sh
python3 test/run.py
```

For a local build, set `ANDROID_HOME` and `HMGAPI_SDK` to the Android SDK and the fork's generated SDK directory. Supply your own mod signing key through `MOD_KEY` and run `bash build.sh`. Keep private keys outside the checkout.
