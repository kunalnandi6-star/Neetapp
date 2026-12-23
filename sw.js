var C="neet-paper-maker-v104";var FILES=["./","./index.html","./manifest.webmanifest","./icons/icon-192.png","./icons/icon-512.png","./icons/icon-maskable-512.png"];
self.addEventListener("install",function(e){e.waitUntil(caches.open(C).then(function(c){return c.addAll(FILES)}).then(function(){return self.skipWaiting()}))});
self.addEventListener("activate",function(e){e.waitUntil(caches.keys().then(function(k){return Promise.all(k.filter(function(x){return x!==C}).map(function(x){return caches.delete(x)}))}).then(function(){return self.clients.claim()}))});
self.addEventListener("fetch",function(e){var q=e.request;if(q.method!=="GET")return;
if(q.mode==="navigate"||/\/(index\.html)?$/.test(new URL(q.url).pathname)){e.respondWith(fetch(q,{cache:"no-store"}).then(function(n){var cp=n.clone();caches.open(C).then(function(c){c.put("./index.html",cp)});return n}).catch(function(){return caches.match("./index.html")}));return}
e.respondWith(caches.match(q,{ignoreSearch:true}).then(function(r){return r||fetch(q).then(function(n){var cp=n.clone();caches.open(C).then(function(c){c.put(q,cp)});return n})}))});
