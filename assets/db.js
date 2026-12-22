function abrir(){return new Promise((ok,no)=>{const r=indexedDB.open('biblioteca',1);
r.onupgradeneeded=()=>r.result.createObjectStore('juegos',{keyPath:'id'});r.onsuccess=()=>ok(r.result);r.onerror=()=>no(r.error)})}
async function tx(modo,fn){const db=await abrir();return new Promise((ok,no)=>{const t=db.transaction('juegos',modo),q=fn(t.objectStore('juegos'));
t.oncomplete=()=>ok(q.result);t.onabort=t.onerror=()=>no(t.error)})}
