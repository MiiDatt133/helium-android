/*
 * Helium fingerprint hardening (document-start).
 *
 * The goal is NOT to be random - randomness is itself a fingerprint. Every
 * override below snaps a value to a common, widely shared one, or adds
 * deterministic noise, so this browser blends into the crowd.
 *
 * Rules followed here:
 *  - never create impossible combinations (e.g. screen size that contradicts
 *    window.innerWidth, or a timezone that contradicts Accept-Language)
 *  - never mutate the page's own canvas pixels
 *  - never override a value that the HTTP layer still reports differently
 */
(function () {
  'use strict';
  if (window.__heliumFp) return;
  window.__heliumFp = true;

  function def(obj, name, value) {
    try {
      Object.defineProperty(obj, name, {
        get: function () { return value; },
        configurable: true,
        enumerable: true
      });
    } catch (e) {}
  }

  // ---- navigator: collapse to the most common Android/Chrome values ----
  try {
    // armv7l is rare (10.9 bits); armv8l is what most Android phones report.
    def(Navigator.prototype, 'platform', 'Linux armv8l');
    def(Navigator.prototype, 'hardwareConcurrency', 4);
    def(Navigator.prototype, 'deviceMemory', 4);
    def(Navigator.prototype, 'maxTouchPoints', 5);
    def(Navigator.prototype, 'vendor', 'Google Inc.');
    def(Navigator.prototype, 'webdriver', false);
    def(Navigator.prototype, 'cookieEnabled', true);
    // navigator.language(s) is deliberately left alone: the HTTP
    // Accept-Language header still carries the real locale, so overriding only
    // the JS side would create exactly the mismatch trackers look for.
    // navigator.plugins is left alone too - it is already empty in modern
    // Chrome, and forcing a frozen array is itself observable.
    // doNotTrack is deliberately NOT overridden: almost nobody sets it, so
    // forcing a value would make this browser stand out instead of blending in.
  } catch (e) {}

  // ---- timezone: report UTC ----
  // There is no HTTP header carrying the timezone, so this cannot create a
  // header/JS mismatch. Pinning it removes a ~9 bit signal; the cost is that
  // sites display UTC times instead of local ones.
  try {
    Date.prototype.getTimezoneOffset = function () { return 0; };
    if (window.Intl && Intl.DateTimeFormat) {
      var realResolved = Intl.DateTimeFormat.prototype.resolvedOptions;
      Intl.DateTimeFormat.prototype.resolvedOptions = function () {
        var o = realResolved.call(this);
        try { o.timeZone = 'UTC'; } catch (e) {}
        return o;
      };
    }
  } catch (e) {}

  // ---- canvas: deterministic noise on a COPY, never on the page's pixels ----
  // A stable perturbation keeps the hash constant for this browser while moving
  // it off the stock value that stock WebView reports.
  try {
    var SEED = 0x9e3779b9;

    function perturbed(ctx, x, y, w, h) {
      // Capture the real implementation once, before any override is installed,
      // so this helper can never recurse into itself.
      var raw = ctx.__heliumRawGetImageData;
      if (!raw) return null;
      var img = raw.call(ctx, x, y, w, h);
      var d = img.data;
      for (var i = 0; i < d.length; i += 4) {
        var n = ((i * 2654435761) ^ SEED) & 3;
        if (n) d[i] = (d[i] + n) & 0xff;
      }
      return img;
    }

    var proto2d = window.CanvasRenderingContext2D && CanvasRenderingContext2D.prototype;
    if (proto2d) {
      var rawGID = proto2d.getImageData;
      Object.defineProperty(proto2d, '__heliumRawGetImageData', {
        value: rawGID, configurable: true, enumerable: false
      });
      proto2d.getImageData = function (x, y, w, h) {
        var img = perturbed(this, x, y, w, h);
        return img || rawGID.call(this, x, y, w, h);
      };
    }

    // toDataURL / toBlob: render through an offscreen copy so the page's own
    // canvas is never written to.
    function cleanDataURL() {
      try {
        var c = document.createElement('canvas');
        c.width = this.width;
        c.height = this.height;
        var cx = c.getContext('2d');
        cx.drawImage(this, 0, 0);
        var raw = cx.__heliumRawGetImageData;
        if (raw) {
          var img = raw.call(cx, 0, 0, c.width, c.height);
          var d = img.data;
          for (var i = 0; i < d.length; i += 4) {
            var n = ((i * 2654435761) ^ SEED) & 3;
            if (n) d[i] = (d[i] + n) & 0xff;
          }
          cx.putImageData(img, 0, 0);
        }
        return c;
      } catch (e) {
        return null;
      }
    }

    if (window.HTMLCanvasElement) {
      var rawURL = HTMLCanvasElement.prototype.toDataURL;
      HTMLCanvasElement.prototype.toDataURL = function () {
        var c = cleanDataURL.call(this);
        return c ? rawURL.apply(c, arguments) : rawURL.apply(this, arguments);
      };
      var rawBlob = HTMLCanvasElement.prototype.toBlob;
      if (rawBlob) {
        HTMLCanvasElement.prototype.toBlob = function () {
          var c = cleanDataURL.call(this);
          return rawBlob.apply(c || this, arguments);
        };
      }
    }
  } catch (e) {}

  // ---- WebGL: report one common Android GPU instead of this device's ----
  // Fingerprinters read the renderer through getExtension('WEBGL_debug_renderer_info')
  // and then getParameter(ext.UNMASKED_VENDOR_WEBGL). Those constants are handed
  // out by the extension object (37445/37446), NOT the GL enum 0x1F00 - patching
  // 0x1F00 alone silently does nothing. Cover both paths and both GL versions.
  try {
    var VENDOR = 'Qualcomm';
    var RENDERER = 'Adreno (TM) 640';
    var UNMASKED_VENDOR = 37445;
    var UNMASKED_RENDERER = 37446;

    function patchGL(protoObj) {
      if (!protoObj) return;

      var origGetParameter = protoObj.getParameter;
      protoObj.getParameter = function (p) {
        if (p === UNMASKED_VENDOR || p === 0x1F00 || p === 0x9245) return VENDOR;
        if (p === UNMASKED_RENDERER || p === 0x1F01 || p === 0x9246) return RENDERER;
        return origGetParameter.call(this, p);
      };

      var origGetExtension = protoObj.getExtension;
      protoObj.getExtension = function (name) {
        var ext = origGetExtension.call(this, name);
        if (ext && typeof name === 'string'
            && name.toLowerCase() === 'webgl_debug_renderer_info') {
          // The extension object exposes the enum values as properties, so
          // rewriting them keeps getParameter and the extension in agreement.
          try {
            Object.defineProperty(ext, 'UNMASKED_VENDOR_WEBGL',
                { value: UNMASKED_VENDOR, configurable: true });
            Object.defineProperty(ext, 'UNMASKED_RENDERER_WEBGL',
                { value: UNMASKED_RENDERER, configurable: true });
          } catch (e) {}
        }
        return ext;
      };
    }
    patchGL(window.WebGLRenderingContext && WebGLRenderingContext.prototype);
    patchGL(window.WebGL2RenderingContext && WebGL2RenderingContext.prototype);
  } catch (e) {}

  // ---- audio: fixed offset on the offline graph used for fingerprinting ----
  // Fingerprint2/EFF build an OfflineAudioContext, then do:
  //     osc.frequency.value = 10000
  // The setter that matters lives on AudioParam.prototype, not on the node's
  // `frequency` property, so patching `frequency` alone changes nothing. Patch
  // the AudioParam instance returned by createOscillator, which keeps live
  // AudioContext playback untouched.
  try {
    var FREQ_OFFSET = 0.37;

    function patchOscillator(AC) {
      if (!AC || !AC.prototype || !AC.prototype.createOscillator) return;
      var createOsc = AC.prototype.createOscillator;
      AC.prototype.createOscillator = function () {
        var osc = createOsc.call(this);
        try {
          var param = osc.frequency;
          var proto = Object.getPrototypeOf(param);
          var d = Object.getOwnPropertyDescriptor(proto, 'value');
          if (!d || !d.get || !d.set) return osc;
          Object.defineProperty(param, 'value', {
            configurable: true,
            enumerable: d.enumerable,
            get: function () { return d.get.call(this); },
            set: function (v) { d.set.call(this, v + FREQ_OFFSET); }
          });
          // Some fingerprinters schedule the tone instead of assigning .value.
          if (param.setValueAtTime) {
            var realSet = param.setValueAtTime;
            param.setValueAtTime = function (v, t) {
              return realSet.call(this, v + FREQ_OFFSET, t);
            };
          }
        } catch (e) {}
        return osc;
      };
    }
    patchOscillator(window.OfflineAudioContext);
    patchOscillator(window.webkitOfflineAudioContext);

    // The rendered sum also depends on the device sample rate (44100 vs 48000),
    // which on its own separates phones into two piles. Pin it to the dominant
    // rate so every Helium build produces the same offline rendering.
    function pinSampleRate(name) {
      var Real = window[name];
      if (typeof Real !== 'function') return;
      function Pinned(channels, length, rate) {
        return new Real(channels, length, 44100);
      }
      Pinned.prototype = Real.prototype;
      try { window[name] = Pinned; } catch (e) {}
    }
    pinSampleRate('OfflineAudioContext');
    pinSampleRate('webkitOfflineAudioContext');
  } catch (e) {}
})();
