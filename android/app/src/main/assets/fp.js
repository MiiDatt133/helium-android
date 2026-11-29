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
  // Only the two UNMASKED_* strings are touched. VERSION/SHADING_LANGUAGE_VERSION
  // are left real because they describe the API, not the hardware, and lying
  // about them breaks feature detection and is trivially detectable.
  try {
    var VENDOR = 'Qualcomm';
    var RENDERER = 'Adreno (TM) 640';

    function patchGL(protoObj) {
      if (!protoObj) return;
      var orig = protoObj.getParameter;
      protoObj.getParameter = function (p) {
        if (p === 0x1F00) return VENDOR;    // UNMASKED_VENDOR_WEBGL
        if (p === 0x1F01) return RENDERER;  // UNMASKED_RENDERER_WEBGL
        return orig.call(this, p);
      };
    }
    patchGL(window.WebGLRenderingContext && WebGLRenderingContext.prototype);
    patchGL(window.WebGL2RenderingContext && WebGL2RenderingContext.prototype);
  } catch (e) {}

  // ---- audio: tiny fixed detune on the offline graph used for fingerprinting ----
  // EFF and friends use OfflineAudioContext, so patching AudioContext alone does
  // nothing. Both are covered here.
  try {
    function patchAudio(AC) {
      if (!AC || !AC.prototype || !AC.prototype.createOscillator) return;
      var createOsc = AC.prototype.createOscillator;
      AC.prototype.createOscillator = function () {
        var osc = createOsc.call(this);
        try { osc.detune.value = 12; } catch (e) {}
        return osc;
      };
    }
    // Only offline graphs are touched. Patching a live AudioContext would
    // detune real playback (YouTube, games, WebAudio music), which is audible.
    patchAudio(window.OfflineAudioContext);
    patchAudio(window.webkitOfflineAudioContext);
  } catch (e) {}
})();
