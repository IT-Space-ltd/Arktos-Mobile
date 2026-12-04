// SPDX-License-Identifier: MPL-2.0
// Copyright 2020 CookieJarApps and Arktos contributors
(function () {
    'use strict';

    if (document.querySelector('.amp_r') !== null) {
        var amp = document.getElementsByClassName("amp_r");
        for (var element of Array.from(amp)) {
            delete element.dataset.amp;
            delete element.dataset.ampCur;
            delete element.dataset.ampTitle;
            delete element.dataset.ampVgi;
            element.removeAttribute('ping');
            element.removeAttribute('jsaction');
            element.removeAttribute('oncontextmenu');
            element.classList.remove("amp_r");
        }
    }

    // Still AMP :( — follow <link rel="canonical"> back to the real page.
    var h = document.getElementsByTagName('html');
    var isAmpDoc = h.length > 0 &&
        (h[0].getAttribute('amp') !== null || h[0].getAttribute('⚡') !== null);
    if (isAmpDoc && window.location.href.includes("amp")) {
        var eles = document.getElementsByTagName('link');
        for (var link of eles) {
            if (link.getAttribute('rel') === 'canonical') {
                window.location.replace(link.getAttribute('href'));
            }
        }
    }
}());
