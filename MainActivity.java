// ১. অবজেক্ট তৈরি করুন
MicSoundManager micManager = new MicSoundManager(this);

// ২. স্পিকার ও লাউডনেস অন করুন
micManager.enableHighSpeakerAndCallMode();

// ৩. আপনার প্রতিটি WebView-তে যুক্ত করুন (loadUrl করার আগে)
micManager.attachToWebView(webView1);
webView1.loadUrl("https://www.messenger.com/");

// ৪. WebViewClient.onPageFinished()-এর ভেতর ব্যাকআপ হিসেবে কল করুন:
// micManager.injectOnPageFinished(view);

// ৫. মাইকের সাউন্ড কমাতে বা বাড়াতে (যেমন: 6.0x বুস্ট):
// micManager.setMicBoostGain(6.0f);
