/*
 * Helium fingerprint hardening (document-start).
 *
 * Strategy: do NOT force one fixed fake value. A fixed value is itself a
 * unique fingerprint, because nobody else reports exactly that value - that is
 * why an earlier version of this file scored 18.4 bits ("unique") on every
 * canvas / WebGL / audio metric. Instead perturb the real values with noise
 * derived from the first-party hostname plus a per-session random salt, which
 * is what Brave's farbling does and what EFF scores as "randomized by first
 * party domain" (~0.9 bits).
 */
(function () {
  'use strict';

  function def(obj, name, value) {
    try {
      Object.defineProperty(obj, name, {
        get: function () { return value; },
        configurable: true,
        enumerable: true
      });
    } catch (e) {}
  }

  function defInstance(name, value) {
    // Chromium binds platform/hardwareConcurrency/deviceMemory as native own
    // accessors on the navigator instance. defineProperty alone loses to the
    // native getter, so drop the own property first, then install ours.
    try { delete navigator[name]; } catch (e) {}
    try {
      Object.defineProperty(navigator, name, {
        get: function () { return value; },
        configurable: true,
        enumerable: true
      });
    } catch (e) {}
  }

  function fnv1a(str) {
    var h = 0x811c9dc5;
    for (var i = 0; i < str.length; i++) {
      h ^= str.charCodeAt(i);
      h = (h * 0x01000193) >>> 0;
    }
    return h >>> 0;
  }

  function sessionSalt() {
    try {
      var s = window.sessionStorage.getItem('__helium_s');
      if (!s) {
        s = String(Math.random()).slice(2) + String(Date.now());
        window.sessionStorage.setItem('__helium_s', s);
      }
      return s;
    } catch (e) {
      return String(Math.random()).slice(2);
    }
  }

  var HOST = '';
  try { HOST = window.location.hostname || ''; } catch (e) {}
  var SEED = fnv1a(HOST + '|' + sessionSalt());

  function noise(i) {
    // (i * K) & 3 collapses to a constant: i advances by 4 and K is odd, so
    // every pixel got the same delta and SEED=0 meant "no perturbation at all".
    var x = (i * 2654435761) >>> 0;
    x ^= x >>> 13;
    x = (x * 1274126177) >>> 0;
    x ^= SEED >>> 0;
    x ^= x >>> 16;
    return x & 7;
  }

  // ---- navigator: collapse to the most common Android/Chrome values ----
  try {
    // 64-bit Android is the overwhelming majority; this device is 32-bit, and
    // "Linux armv8l" was worth 8.16 bits on its own.
    def(Navigator.prototype, 'platform', 'Linux aarch64');
    defInstance('platform', 'Linux aarch64');
    def(Navigator.prototype, 'hardwareConcurrency', 4);
    defInstance('hardwareConcurrency', 4);
    def(Navigator.prototype, 'deviceMemory', 4);
    defInstance('deviceMemory', 4);
    def(Navigator.prototype, 'webdriver', false);
    def(Navigator.prototype, 'plugins', Object.freeze([]));
    // navigator.language is derived from the same process locale as the
    // Accept-Language header, so pin both to en-US to keep them consistent.
    def(Navigator.prototype, 'language', 'en-US');
    defInstance('language', 'en-US');
    def(Navigator.prototype, 'languages', Object.freeze(['en-US', 'en']));
    defInstance('languages', Object.freeze(['en-US', 'en']));
  } catch (e) {}

  // ---- timezone: report UTC (opt-out via Settings) ----
  // No HTTP header carries the timezone, so this cannot create a mismatch.
  // Fingerprint.install() prepends a flag so the block can be disabled.
  try {
    if (window.__heliumTzShield === false) throw 0;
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

  // ---- canvas ----
  try {
    var proto2d = window.CanvasRenderingContext2D && CanvasRenderingContext2D.prototype;
    if (proto2d) {
      var rawGID = proto2d.getImageData;
      Object.defineProperty(proto2d, '__heliumRawGetImageData', {
        value: rawGID, configurable: true, enumerable: false
      });

      // getImageData returns a copy, so perturbing it cannot damage the page.
      function perturb(data) {
        for (var i = 0; i < data.length; i += 4) {
          var n = noise(i);
          if (n) data[i] = (data[i] + n) & 0xff;
        }
      }

      proto2d.getImageData = function (x, y, w, h) {
        var img = rawGID.call(this, x, y, w, h);
        try { perturb(img.data); } catch (e) {}
        return img;
      };

      function offscreenCopy(src) {
        var c = document.createElement('canvas');
        c.width = src.width;
        c.height = src.height;
        var cx = c.getContext('2d');
        cx.drawImage(src, 0, 0);
        var img = cx.__heliumRawGetImageData.call(cx, 0, 0, c.width, c.height);
        perturb(img.data);
        cx.putImageData(img, 0, 0);
        return c;
      }

      if (window.HTMLCanvasElement) {
        var rawURL = HTMLCanvasElement.prototype.toDataURL;
        HTMLCanvasElement.prototype.toDataURL = function () {
          try { return rawURL.apply(offscreenCopy(this), arguments); }
          catch (e) { return rawURL.apply(this, arguments); }
        };
        var rawBlob = HTMLCanvasElement.prototype.toBlob;
        if (rawBlob) {
          HTMLCanvasElement.prototype.toBlob = function () {
            try { return rawBlob.apply(offscreenCopy(this), arguments); }
            catch (e) { return rawBlob.apply(this, arguments); }
          };
        }
      }
    }
  } catch (e) {}

  // ---- WebGL ----
  try {
    var VENDOR = null;   // null = keep the device's real GPU string
    var RENDERER = null;
    var UNMASKED_VENDOR = 37445;
    var UNMASKED_RENDERER = 37446;

    function patchGL(protoObj) {
      if (!protoObj) return;

      var origGetParameter = protoObj.getParameter;
      protoObj.getParameter = function (p) {
        // VENDOR/RENDERER are null when the user keeps the real GPU string.
        if (VENDOR !== null && (p === UNMASKED_VENDOR || p === 0x9245)) return VENDOR;
        if (RENDERER !== null && (p === UNMASKED_RENDERER || p === 0x9246)) return RENDERER;
        return origGetParameter.call(this, p);
      };

      // The WebGL fingerprint hash is built from rendered pixels, so the vendor
      // string alone is not enough - readPixels needs the same treatment.
      var origReadPixels = protoObj.readPixels;
      if (origReadPixels) {
        protoObj.readPixels = function () {
          var r = origReadPixels.apply(this, arguments);
          try {
            var buf = arguments[6];
            if (buf && buf.length) {
              for (var i = 0; i < buf.length; i += 4) {
                var n = noise(i);
                if (n) buf[i] = (buf[i] + n) & 0xff;
              }
            }
          } catch (e) {}
          return r;
        };
      }
    }
    patchGL(window.WebGLRenderingContext && WebGLRenderingContext.prototype);
    patchGL(window.WebGL2RenderingContext && WebGL2RenderingContext.prototype);
  } catch (e) {}

  // ---- audio ----
  try {
    // Per-domain offset. A constant offset would put every Helium user on the
    // same unusual value, which is worse than the stock value.
    var FREQ_OFFSET = ((SEED % 97) / 1000) + 0.05;

    function patchOscillator(AC) {
      if (!AC || !AC.prototype || !AC.prototype.createOscillator) return;
      var createOsc = AC.prototype.createOscillator;
      AC.prototype.createOscillator = function () {
        var osc = createOsc.call(this);
        try {
          var param = osc.frequency;
          var proto = Object.getPrototypeOf(param);
          var d = Object.getOwnPropertyDescriptor(proto, 'value');
          if (d && d.get && d.set) {
            Object.defineProperty(param, 'value', {
              configurable: true,
              enumerable: d.enumerable,
              get: function () { return d.get.call(this); },
              set: function (v) { d.set.call(this, v + FREQ_OFFSET); }
            });
          }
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
    // Only offline graphs: patching a live AudioContext would detune real
    // playback (YouTube, games, WebAudio music), which is audible.
    patchOscillator(window.OfflineAudioContext);
    patchOscillator(window.webkitOfflineAudioContext);

    // Pin the sample rate: 44100 vs 48000 alone splits phones into two piles.
    function pinSampleRate(name) {
      var Real = window[name];
      if (typeof Real !== 'function') return;
      function Pinned(ch, len, rate) { return new Real(ch, len, 44100); }
      Pinned.prototype = Real.prototype;
      try { window[name] = Pinned; } catch (e) {}
    }
    pinSampleRate('OfflineAudioContext');
    pinSampleRate('webkitOfflineAudioContext');
  } catch (e) {}
})();
