package eu.kanade.tachiyomi.extension.tr.sadscans

import keiyoushi.utils.toJsonString

/** Keeps the start of the reader's own API replies for the test build's report. */
const val RECORD_API_SCRIPT = """
(function () {
  var calls = window.__calls = [];
  var original = window.fetch;
  window.fetch = function (input) {
    var url = String(input && input.url || input);
    var promise = original.apply(this, arguments);
    if (url.indexOf('/api/') >= 0 && !/auth|session|user|login/i.test(url)) {
      promise.then(function (response) {
        return response.clone().text().then(function (text) {
          calls.push(response.status + ' ' + url.slice(0, 160) + '\n' + text.slice(0, 500));
        });
      }).catch(function () {});
    }
    return promise;
  };
})();
"""

/**
 * Scrolls through the reader and returns a [ReaderDto] as JSON text. Page images have the chapter's id in their path;
 * where the reader draws them on a canvas, they only show up among the page's network requests.
 */
fun readerScript(chapterId: String) = """
(function (id) {
  if (location.pathname.indexOf('/reader/') !== 0 || !document.body) return null;
  var state = window.__reader || (window.__reader = { start: Date.now(), key: '', stable: 0 });

  function unwrap(raw) {
    var url = new URL(raw, location.href);
    var inner = url.pathname === '/_next/image' && url.searchParams.get('url');
    return inner ? new URL(inner, location.href).href : url.href;
  }
  function unique(list) {
    return list.filter(function (url, index) { return list.indexOf(url) === index; });
  }
  function ofChapter(url) {
    return new URL(url).pathname.split('/').indexOf(id) >= 0;
  }

  var elements = Array.from(document.images);
  elements.forEach(function (image) { image.loading = 'eager'; });
  var loaded = elements.filter(function (image) { return /^http/.test(image.currentSrc || image.src); });
  var shown = unique(loaded.map(function (image) { return unwrap(image.currentSrc || image.src); }));
  var large = unique(loaded.filter(function (image) {
    return image.naturalWidth >= 500 && image.naturalHeight >= 500;
  }).map(function (image) { return unwrap(image.currentSrc || image.src); }));
  var requested = unique(performance.getEntriesByType('resource').map(function (entry) { return unwrap(entry.name); }));
  var requestedImages = requested.filter(function (url) {
    return ofChapter(url) && /\.(jpe?g|png|webp|gif|avif)$/i.test(new URL(url).pathname);
  });

  var images = shown.filter(ofChapter);
  var origin = 'img + bölüm kimliği';
  if (!images.length) { images = requestedImages; origin = 'ağ isteği + bölüm kimliği'; }
  if (!images.length) { images = large; origin = 'büyük img'; }

  var root = document.scrollingElement;
  var bottom = root.scrollTop + window.innerHeight >= root.scrollHeight - 5;
  window.scrollBy(0, Math.max(window.innerHeight, 600));
  var key = images.length + '/' + requested.length + '/' + root.scrollHeight;
  state.stable = key === state.key && bottom ? state.stable + 1 : 0;
  state.key = key;

  var elapsed = Date.now() - state.start;
  var ready = state.stable >= (images.length ? 3 : 10) || elapsed > 45000;
  var canvases = Array.from(document.querySelectorAll('canvas'));
  return JSON.stringify({
    ready: ready,
    images: images,
    report: !ready ? '' : [
      'Adres: ' + location.pathname,
      'Başlık: ' + document.title,
      'Süre: ' + elapsed + ' ms, yükseklik: ' + root.scrollHeight + ', pencere: ' + window.innerWidth + 'x' + window.innerHeight,
      'Seçilen: ' + images.length + ' (' + origin + ')',
      'img: ' + elements.length + ', büyük: ' + large.length + ', canvas: ' + canvases.length +
        ' ' + canvases.slice(0, 3).map(function (canvas) { return canvas.width + 'x' + canvas.height; }).join(' '),
      '',
      'IMG:'
    ].concat(shown.slice(0, 12).map(function (url) { return url.slice(0, 200); }), ['', 'AĞ:'],
      requested.filter(function (url) { return !/\/_next\/static\/|\/cdn-cgi\//.test(url); })
        .slice(0, 25).map(function (url) { return url.slice(0, 200); }),
      ['', 'API:'], (window.__calls || []).slice(0, 6),
      ['', 'METİN:', document.body.innerText.slice(0, 300)]).join('\n')
  });
})(${chapterId.toJsonString()})
"""
