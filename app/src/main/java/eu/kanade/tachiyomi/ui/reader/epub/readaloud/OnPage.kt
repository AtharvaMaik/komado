package eu.kanade.tachiyomi.ui.reader.epub.readaloud

import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication

/** Where a sentence is compared with the page on screen. */
enum class OnPage { BEFORE, VISIBLE, AFTER, UNKNOWN }

/** Finds where the sentence at [locator] is compared with the page [navigator] shows. */
@OptIn(ExperimentalReadiumApi::class)
suspend fun whereOnPage(
    navigator: EpubNavigatorFragment,
    publication: Publication,
    locator: Locator,
): OnPage {
    val resources = publication.readingOrder.map { it.href.toString() }
    val shown = resources.indexOf(navigator.currentLocator.value.href.toString())
    val wanted = resources.indexOf(locator.href.toString())
    if (wanted < shown) return OnPage.BEFORE
    if (wanted > shown) return OnPage.AFTER

    val selector = locator.locations.otherLocations["cssSelector"] as? String
    val text = locator.text.highlight ?: return OnPage.UNKNOWN
    val script = "($FIND_ON_PAGE)(${JSONObject.quote(selector.orEmpty())}, ${JSONObject.quote(text)})"
    return when (navigator.evaluateJavascript(script)) {
        "-1" -> OnPage.BEFORE
        "0" -> OnPage.VISIBLE
        "1" -> OnPage.AFTER
        else -> OnPage.UNKNOWN
    }
}

/** Looks for the text ignoring white space, as the book's source is spaced differently from its content. */
private const val FIND_ON_PAGE = """
function(selector, text) {
    var root = (selector && document.querySelector(selector)) || document.body;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var joined = '';
    var places = [];
    var node;
    while ((node = walker.nextNode())) {
        var value = node.nodeValue;
        for (var i = 0; i < value.length; i++) {
            if (!/\s/.test(value[i])) {
                joined += value[i];
                places.push([node, i]);
            }
        }
    }
    var wanted = text.replace(/\s+/g, '');
    var at = joined.indexOf(wanted);
    if (!wanted || at < 0) return null;
    var range = document.createRange();
    var last = places[at + wanted.length - 1];
    range.setStart(places[at][0], places[at][1]);
    range.setEnd(last[0], last[1] + 1);
    var box = range.getBoundingClientRect();
    var rightToLeft = getComputedStyle(document.documentElement).direction === 'rtl';
    if (box.bottom <= 0) return -1;
    if (box.top >= window.innerHeight) return 1;
    if (box.right <= 0) return rightToLeft ? 1 : -1;
    if (box.left >= window.innerWidth) return rightToLeft ? -1 : 1;
    return 0;
}
"""
