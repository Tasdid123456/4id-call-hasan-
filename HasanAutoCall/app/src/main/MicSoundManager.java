package com.hasan.autocall;

import android.content.Context;
import android.media.AudioManager;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MicSoundManager {

    private final Context context;
    private final List<WebView> attachedWebViews = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private LoudnessEnhancer loudnessEnhancer;

    public MicSoundManager(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * যেকোনো WebView-তে অল-টাইম বুস্টার মাইক + Voice Lab + Limiter যুক্ত করবে।
     * WebView-তে loadUrl("https://www.messenger.com/") করার আগেই এটি কল করুন।
     */
    public void attachToWebView(WebView webView) {
        if (!attachedWebViews.contains(webView)) {
            attachedWebViews.add(webView);
        }

        String js = getVoiceLabScript();

        // পেজ লোড হওয়ার শুরুতেই (document_start) মাইক বুস্টার বসিয়ে দেবে
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, js, Collections.singleton("*"));
        }
    }

    /**
     * যদি WebViewClient.onPageFinished ব্যবহার করেন, সেখানেও এটি কল করতে পারেন (ব্যাকআপ হিসেবে)।
     */
    public void injectOnPageFinished(WebView webView) {
        webView.evaluateJavascript(getVoiceLabScript(), null);
    }

    /**
     * ফোনের স্পিকার অন এবং ভলিউম সর্বোচ্চ + LoudnessEnhancer (+12dB) চালু করবে।
     */
    public void enableHighSpeakerAndCallMode() {
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                am.setSpeakerphoneOn(true);
                am.setMicrophoneMute(false);

                int maxCallVol = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL);
                int maxMusicVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maxCallVol, 0);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, maxMusicVol, 0);
            }

            if (loudnessEnhancer == null) {
                loudnessEnhancer = new LoudnessEnhancer(0);
            }
            loudnessEnhancer.setTargetGain(1200); // +12 dB অতিরিক্ত সাউন্ড বুস্ট
            loudnessEnhancer.setEnabled(true);
        } catch (Exception ignored) {
        }
    }

    /**
     * মাইক বুস্ট পাওয়ার কম-বেশি করা (যেমন: 1.0f সাধারণ, 4.5f হাই, 8.0f সর্বোচ্চ)।
     */
    public void setMicBoostGain(float gain) {
        for (WebView wv : attachedWebViews) {
            wv.evaluateJavascript("window.__setHasanMicGain && window.__setHasanMicGain(" + gain + ");", null);
        }
    }

    /**
     * নির্দিষ্ট একটি বক্সের স্পিকার অন বা অফ (Mute) করা।
     */
    public void setBoxSpeakerMuted(WebView webView, boolean muted) {
        webView.evaluateJavascript("window.__setHasanSpeakerMuted && window.__setHasanSpeakerMuted(" + muted + ");", null);
    }

    /**
     * কলের মাইকের সাথে ব্যাকগ্রাউন্ড অডিও/মিউজিক চালানো (MOD BY VPN NISAN ফিচার)।
     */
    public void playBackgroundAudioInCall(Uri audioUri) {
        if (audioUri == null) return;
        executor.execute(() -> {
            try (InputStream is = context.getContentResolver().openInputStream(audioUri);
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                if (is == null) return;
                byte[] buffer = new byte[8192];
                int read;
                long total = 0;
                while ((read = is.read(buffer)) != -1) {
                    total += read;
                    if (total > 8 * 1024 * 1024) { // সর্বোচ্চ 8MB
                        return;
                    }
                    baos.write(buffer, 0, read);
                }
                String base64Audio = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                mainHandler.post(() -> {
                    for (WebView wv : attachedWebViews) {
                        wv.evaluateJavascript("window.__hasanPlayBgAudio && window.__hasanPlayBgAudio('" + base64Audio + "');", null);
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * কলের ব্যাকগ্রাউন্ড অডিও বন্ধ করা।
     */
    public void stopBackgroundAudio() {
        for (WebView wv : attachedWebViews) {
            wv.evaluateJavascript("window.__hasanStopBgAudio && window.__hasanStopBgAudio();", null);
        }
    }

    /**
     * রিসোর্স রিলিজ করা (Activity.onDestroy()-তে কল করুন)।
     */
    public void release() {
        executor.shutdownNow();
        if (loudnessEnhancer != null) {
            try {
                loudnessEnhancer.release();
            } catch (Exception ignored) {
            }
            loudnessEnhancer = null;
        }
        attachedWebViews.clear();
    }

    /**
     * Voice Lab + Booster Mic + Protected Output Limiter + BGM Mixer (JS Engine)
     */
    private String getVoiceLabScript() {
        return "(function(){"
                + "if(window.__HASAN_MIC_CORE__)return;"
                + "window.__HASAN_MIC_CORE__=true;"
                + "window.__hasanMicGainValue=4.5;"
                + "window.__hasanBgGainValue=0.7;"
                + "window.__hasanSpeakerMuted=false;"
                + "window.__hasanPendingBg=null;"
                + "var micGains=[],contexts=[],dests=[],bgSrc=null;"
                + "window.__setHasanMicGain=function(v){"
                + "  window.__hasanMicGainValue=parseFloat(v)||4.5;"
                + "  micGains.forEach(function(g){try{g.gain.value=window.__hasanMicGainValue;}catch(e){}});"
                + "};"
                + "window.__setHasanSpeakerMuted=function(m){"
                + "  window.__hasanSpeakerMuted=!!m;"
                + "  document.querySelectorAll('audio,video').forEach(function(el){"
                + "    try{el.muted=window.__hasanSpeakerMuted;el.volume=window.__hasanSpeakerMuted?0:1;}catch(e){}"
                + "  });"
                + "};"
                + "function startBg(ctx,dest,b64){"
                + "  try{"
                + "    if(bgSrc){try{bgSrc.stop();}catch(e){}bgSrc=null;}"
                + "    if(!b64)return;"
                + "    var bin=atob(b64),len=bin.length,bytes=new Uint8Array(len);"
                + "    for(var i=0;i<len;i++)bytes[i]=bin.charCodeAt(i);"
                + "    ctx.decodeAudioData(bytes.buffer.slice(0),function(buf){"
                + "      var s=ctx.createBufferSource();s.buffer=buf;s.loop=true;"
                + "      var g=ctx.createGain();g.gain.value=window.__hasanBgGainValue;"
                + "      s.connect(g);g.connect(dest);s.start(0);bgSrc=s;"
                + "    });"
                + "  }catch(e){}"
                + "}"
                + "window.__hasanPlayBgAudio=function(b64){"
                + "  window.__hasanPendingBg=b64;"
                + "  for(var i=0;i<contexts.length;i++)startBg(contexts[i],dests[i],b64);"
                + "};"
                + "window.__hasanStopBgAudio=function(){"
                + "  window.__hasanPendingBg=null;"
                + "  if(bgSrc){try{bgSrc.stop();}catch(e){}bgSrc=null;}"
                + "};"
                + "if(navigator.mediaDevices&&navigator.mediaDevices.getUserMedia){"
                + "  var orig=navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);"
                + "  navigator.mediaDevices.getUserMedia=async function(constraints){"
                + "    var stream=await orig(constraints);"
                + "    try{"
                + "      if(constraints&&constraints.audio&&stream.getAudioTracks().length>0){"
                + "        var AC=window.AudioContext||window.webkitAudioContext;"
                + "        var ctx=new AC();"
                + "        if(ctx.state==='suspended')await ctx.resume();"
                + "        var src=ctx.createMediaStreamSource(stream);"
                + "        var hp=ctx.createBiquadFilter();hp.type='highpass';hp.frequency.value=90;"
                + "        var bass=ctx.createBiquadFilter();bass.type='lowshelf';bass.frequency.value=200;bass.gain.value=4.0;"
                + "        var pres=ctx.createBiquadFilter();pres.type='peaking';pres.frequency.value=2600;pres.Q.value=1.0;pres.gain.value=6.0;"
                + "        var gain=ctx.createGain();gain.gain.value=window.__hasanMicGainValue;micGains.push(gain);"
                + "        var lim=ctx.createDynamicsCompressor();lim.threshold.value=-10;lim.knee.value=2;lim.ratio.value=20;lim.attack.value=0.001;lim.release.value=0.1;"
                + "        var dest=ctx.createMediaStreamDestination();"
                + "        src.connect(hp);hp.connect(bass);bass.connect(pres);pres.connect(gain);gain.connect(lim);lim.connect(dest);"
                + "        contexts.push(ctx);dests.push(dest);"
                + "        if(window.__hasanPendingBg)startBg(ctx,dest,window.__hasanPendingBg);"
                + "        var out=new MediaStream();"
                + "        dest.stream.getAudioTracks().forEach(function(t){out.addTrack(t);});"
                + "        stream.getVideoTracks().forEach(function(t){out.addTrack(t);});"
                + "        return out;"
                + "      }"
                + "    }catch(e){}"
                + "    return stream;"
                + "  };"
                + "}"
                + "setInterval(function(){"
                + "  document.querySelectorAll('audio,video').forEach(function(el){"
                + "    try{el.muted=window.__hasanSpeakerMuted;el.volume=window.__hasanSpeakerMuted?0:1;}catch(e){}"
                + "  });"
                + "},800);"
                + "})();";
    }
}
