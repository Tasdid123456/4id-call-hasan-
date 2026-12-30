(function () {
    if (window.__HASAN_BOOSTER_LOADED__) return;
    window.__HASAN_BOOSTER_LOADED__ = true;

    window.__hasanMicGainValue = 4.0; // ডিফল্ট হাই বুস্টার গেইন (4x)
    window.__hasanSpeakerMuted = false;

    const activeGainNodes = [];

    window.__setHasanMicGain = function (val) {
        window.__hasanMicGainValue = parseFloat(val) || 4.0;
        activeGainNodes.forEach(function (g) {
            try { g.gain.value = window.__hasanMicGainValue; } catch (e) {}
        });
    };

    window.__setHasanSpeakerMuted = function (muted) {
        window.__hasanSpeakerMuted = !!muted;
        document.querySelectorAll('audio, video').forEach(function (el) {
            try {
                el.muted = window.__hasanSpeakerMuted;
                el.volume = window.__hasanSpeakerMuted ? 0.0 : 1.0;
            } catch (e) {}
        });
    };

    // WebRTC getUserMedia হুক — কলে উঠলেই অটো বুস্টার মাইক চালু হবে
    if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
        const origGetUserMedia = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
        navigator.mediaDevices.getUserMedia = async function (constraints) {
            const stream = await origGetUserMedia(constraints);
            try {
                if (constraints && constraints.audio && stream.getAudioTracks().length > 0) {
                    const AudioCtx = window.AudioContext || window.webkitAudioContext;
                    const ctx = new AudioCtx();
                    if (ctx.state === 'suspended') {
                        await ctx.resume();
                    }

                    const source = ctx.createMediaStreamSource(stream);

                    // ব্যাকগ্রাউন্ড লো নয়েজ ফিল্টার
                    const highpass = ctx.createBiquadFilter();
                    highpass.type = 'highpass';
                    highpass.frequency.value = 95;

                    // প্রেজেন্স ও ভয়েস ক্ল্যারিটি বুস্ট
                    const presence = ctx.createBiquadFilter();
                    presence.type = 'peaking';
                    presence.frequency.value = 2500;
                    presence.Q.value = 1.0;
                    presence.gain.value = 5.0;

                    // হাই বুস্টার গেইন
                    const gainNode = ctx.createGain();
                    gainNode.gain.value = window.__hasanMicGainValue;
                    activeGainNodes.push(gainNode);

                    // প্রটেক্টেড আউটপুট লিমিটার (সাউন্ড না ফেটে লাউড রাখবে)
                    const compressor = ctx.createDynamicsCompressor();
                    compressor.threshold.value = -16;
                    compressor.knee.value = 6;
                    compressor.ratio.value = 12;
                    compressor.attack.value = 0.003;
                    compressor.release.value = 0.15;

                    const dest = ctx.createMediaStreamDestination();

                    source.connect(highpass);
                    highpass.connect(presence);
                    presence.connect(gainNode);
                    gainNode.connect(compressor);
                    compressor.connect(dest);

                    const boostedStream = new MediaStream();
                    dest.stream.getAudioTracks().forEach(t => boostedStream.addTrack(t));
                    stream.getVideoTracks().forEach(t => boostedStream.addTrack(t));
                    return boostedStream;
                }
            } catch (err) {
                console.log('Hasan Booster fallback:', err);
            }
            return stream;
        };
    }

    // স্পিকার ভলিউম মনিটর
    setInterval(function () {
        document.querySelectorAll('audio, video').forEach(function (el) {
            try {
                if (window.__hasanSpeakerMuted) {
                    el.muted = true;
                    el.volume = 0.0;
                } else {
                    el.muted = false;
                    el.volume = 1.0;
                }
            } catch (e) {}
        });
    }, 800);

    // কল জয়েন / শুরু করার ফাংশন
    window.__hasanJoinCall = function () {
        const keywords = [
            'join call', 'join audio', 'join video', 'join',
            'start a voice call', 'audio call', 'start audio call',
            'answer', 'accept', 'কল', 'জয়েন'
        ];
        const els = Array.from(document.querySelectorAll('[role="button"], button, a'));
        for (const kw of keywords) {
            for (const el of els) {
                const label = ((el.getAttribute('aria-label') || '') + ' ' + (el.innerText || '')).toLowerCase().trim();
                if (label.includes(kw) && el.offsetParent !== null) {
                    el.click();
                    return 'clicked:' + label;
                }
            }
        }
        return 'not_found';
    };

    // কল কাটার ফাংশন
    window.__hasanEndCall = function () {
        const keywords = [
            'leave call', 'end call', 'hang up', 'leave', 'decline', 'end', 'কল শেষ'
        ];
        const els = Array.from(document.querySelectorAll('[role="button"], button, a'));
        for (const kw of keywords) {
            for (const el of els) {
                const label = ((el.getAttribute('aria-label') || '') + ' ' + (el.innerText || '')).toLowerCase().trim();
                if (label.includes(kw) && el.offsetParent !== null) {
                    el.click();
                    return 'ended:' + label;
                }
            }
        }
        return 'not_found';
    };
})();
