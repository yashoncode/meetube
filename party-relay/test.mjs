// Runs a small party against a relay: node test.mjs [http://localhost:8787] [--handover]
import assert from "node:assert";
const base = process.argv[2] || "http://localhost:8787";
const { code, key } = await (await fetch(base + "/new", { method: "POST" })).json();
assert.match(code, /^[A-Z2-9]{6}$/);

function join(room, headers) {
  const ws = new WebSocket(base.replace("http", "ws") + "/room/" + room, { headers });
  const got = [], waiting = [];
  ws.onmessage = (e) => {
    got.push(JSON.parse(e.data));
    waiting.splice(0).forEach((f) => f());
  };
  const closed = new Promise((r) => (ws.onclose = r));
  const next = async (test, wait = 8000) => {
    const until = Date.now() + wait;
    for (;;) {
      const i = got.findIndex(test);
      if (i >= 0) return got.splice(i, 1)[0];
      if (Date.now() > until) throw new Error("timed out waiting for " + test);
      await Promise.race([new Promise((r) => waiting.push(r)), new Promise((r) => setTimeout(r, 500))]);
    }
  };
  const ready = new Promise((ok, no) => ((ws.onopen = ok), (ws.onerror = () => no(new Error("refused")))));
  return { ws, got, next, ready, closed, send: (m) => ws.send(JSON.stringify(m)) };
}
const song = { t: "state", videoId: "dQw4w9WgXcQ", music: true, title: "Song", position: 5000, playing: true, speed: 1 };

const host = join(code, { Authorization: "Bearer " + key });
await host.ready;
host.send(song);
host.send({ t: "ping", c: 7 });
const pong = await host.next((m) => m.t === "pong");
assert.equal(pong.c, 7);
assert(pong.s > 1e12);

const guest = join(code.toLowerCase());
await guest.ready;
const late = await guest.next((m) => m.t === "state"); // someone joining late gets what plays now
assert.equal(late.videoId, song.videoId);
assert(late.at > 1e12);
await host.next((m) => m.t === "people" && m.n === 2 && m.host);

guest.send({ t: "name", name: "  Ravi\n\u202e " + "x".repeat(50) });
host.send({ t: "name", name: "Asha" });
const named = await host.next((m) => m.t === "people" && m.names[0] === "Asha" && m.names[1]); // the host first
assert.match(named.names[1], /^Ravi +x+$/);
assert.equal(named.names[1].length, 24);
guest.send({ t: "name", name: "Someone else" }); // a name stays

guest.send({ ...song, position: 1 }); // a guest can't steer
host.send({ ...song, videoId: "<script>" }); // nor can a bad id pass
host.send({ ...song, position: 9000, playing: false });
const paused = await guest.next((m) => m.t === "state");
assert.equal(paused.position, 9000);
assert.equal(paused.playing, false);
assert(!host.got.some((m) => m.t === "state"));
assert(!host.got.some((m) => m.names?.includes("Someone else")));

await assert.rejects(join(code, { Authorization: "Bearer wrong" }).ready);
await assert.rejects(join("ZZZZZZ").ready);

const again = join(code, { Authorization: "Bearer " + key }); // the host's network dropped and came back
await again.ready;
assert.equal((await host.closed).code, 4000);
const kept = await again.next((m) => m.t === "state"); // and the room remembers what played
assert.equal(kept.position, 9000);

// the up next list: a guest adds and removes their own, the host can keep it to themselves, what plays leaves it
const list = (who, test) => who.next((m) => m.t === "queue" && test(m));
const second = join(code);
await second.ready;
second.send({ t: "name", name: "Mia", v: 2, me: "mia-phone" });
second.send({ t: "add", videoId: "jNQXAC9IVRw", title: "Zoo", artist: "jawed", music: false });
const [zoo] = (await list(again, (q) => q.items.length === 1)).items;
assert.equal(zoo.by, "Mia");
second.send({ t: "add", videoId: "jNQXAC9IVRw", title: "Zoo again" }); // once is enough
again.send({ t: "add", videoId: "9bZkp7q19f0", title: "Host's" });
const two = await list(second, (q) => q.items.length === 2);
second.send({ t: "remove", id: two.items[1].id }); // not theirs
second.send({ t: "lock", on: true }); // nor this
again.send({ t: "lock", on: true });
assert.equal((await list(second, (q) => !q.open)).items.length, 2);
second.send({ t: "add", videoId: "aaaaaaaaaaa", title: "Too late" });
second.send({ t: "remove", id: zoo.id });
assert.equal((await list(again, (q) => !q.open && q.items.length === 1)).items[0].title, "Host's");
again.send({ ...song, videoId: "9bZkp7q19f0" });
await list(second, (q) => q.items.length === 0);

if (process.argv.includes("--handover")) { // a minute: the host is gone for good, the guest here longest goes on
  const mark = Date.now();
  again.ws.close();
  const crown = await second.next((m) => m.t === "host", 60000);
  assert(crown.on && crown.key && Date.now() - mark > 40000);
  await guest.next((m) => m.t === "people" && m.host && m.names[0] === "Mia"); // the older app was passed over
  second.send({ ...song, videoId: "jNQXAC9IVRw" });
  await guest.next((m) => m.t === "state" && m.videoId === "jNQXAC9IVRw");
  const former = join(code, { Authorization: "Bearer " + key }); // the first host is back, as a guest
  await former.ready;
  assert.equal((await former.next((m) => m.t === "host")).on, false);
  former.send({ ...song, videoId: "ccccccccccc" });
  former.send({ t: "end" });
  const back = join(code, { Authorization: "Bearer " + crown.key }); // the new one's key works like any host's
  await back.ready;
  assert.equal((await back.next((m) => m.t === "state")).videoId, "jNQXAC9IVRw");
  again.send = back.send;
  console.log("handover OK");
}
again.send({ t: "end" });
await guest.next((m) => m.t === "end");
await guest.closed;
await assert.rejects(join(code).ready); // gone for good
assert.equal((await fetch(base + "/j/" + code)).status, 200);
assert.equal((await fetch(base + "/j/%3Cb%3E")).status, 404);
console.log("party OK");
process.exit(0);
