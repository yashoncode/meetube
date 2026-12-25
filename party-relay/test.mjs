// Runs a small party against a relay: node test.mjs [http://localhost:8787] [--handover]
import assert from "node:assert";
const base = process.argv[2] || "http://localhost:8787";
const { code, key } = await (await fetch(base + "/new", { method: "POST" })).json();
assert.match(code, /^[A-Z2-9]{6}$/);
for (const [asks, lang, says] of [["ru-RU,ru;q=0.9,en;q=0.8", "ru", "Вас пригласили"], ["en-US,ru;q=0.5", "en", "You're invited"], ["", "en", "You're invited"]]) {
  const page = await (await fetch(base + "/j/" + code, { headers: { "Accept-Language": asks } })).text();
  assert(page.includes(`lang="${lang}"`) && page.includes(says) && page.includes(code), "invite page: " + asks);
}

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

// the chat: to phones that have it, with what was said before for who comes late
const ana = join(code), bo = join(code);
await Promise.all([ana.ready, bo.ready]);
ana.send({ t: "say", text: "too early" }); // no name yet
ana.send({ t: "name", name: "Ana", v: 2, me: "ana-phone", chat: 1 });
const hi = await ana.next((m) => m.t === "chat");
assert.deepEqual(hi.items, []);
bo.send({ t: "name", name: "Bo", v: 2, me: "bo-phone", chat: 1 });
const bos = (await bo.next((m) => m.t === "chat")).you;
assert.notEqual(bos, hi.you);
ana.send({ t: "say", text: "  hi\u202e @Bo\n\n\n\u0007👋 " + "x".repeat(400) });
const one = await bo.next((m) => m.t === "say");
assert(one.text.startsWith("hi  @Bo\n") && one.text.includes("👋") && [...one.text].length <= 300, one.text);
assert.equal(one.name, "Ana");
assert.equal(one.p, hi.you);
bo.send({ t: "react", id: one.id, e: "<b>" });
bo.send({ t: "react", id: one.id, e: "🔥" });
assert.deepEqual((await ana.next((m) => m.t === "react")).r, { "🔥": [bos] });
bo.send({ t: "react", id: one.id, e: "❤️" }); // instead of the first
assert.deepEqual((await ana.next((m) => m.t === "react")).r, { "❤️": [bos] });
bo.send({ t: "unsay", id: one.id }); // not theirs
bo.send({ t: "say", text: " \n " });
bo.send({ t: "say", text: "two" });
await ana.next((m) => m.t === "say" && m.text === "two");
const cy = join(code);
await cy.ready;
cy.send({ t: "name", name: "Cy", v: 2, me: "cy-phone", chat: 1 });
const before = (await cy.next((m) => m.t === "chat")).items;
assert.deepEqual(before.map((m) => m.r), [{ "❤️": [bos] }, {}]);
again.send({ t: "unsay", id: before[1].id }); // the older host has no chat: nothing
ana.send({ t: "unsay", id: one.id });
assert.equal((await cy.next((m) => m.t === "unsay")).id, one.id);
for (let i = 0; i < 20; i++) cy.send({ t: "say", text: "spam " + i });
await ana.next((m) => m.text === "spam 11");
cy.send({ t: "ping", c: 1 });
await cy.next((m) => m.t === "pong"); // too much is dropped, the phone stays
assert(!ana.got.some((m) => m.text === "spam 12"));
assert(!second.got.some((m) => ["chat", "say", "react", "unsay"].includes(m.t))); // an app without the chat
ana.send({ t: "add", videoId: "bbbbbbbbbbb", title: "Hers" });
again.send({ t: "lock", on: false });
await ana.next((m) => m.t === "queue" && m.open);
ana.send({ t: "add", videoId: "bbbbbbbbbbb", title: "Hers" });
assert.equal((await ana.next((m) => m.t === "queue" && m.items.length)).items[0].me, "ana-phone");
assert.equal((await bo.next((m) => m.t === "queue" && m.items.length)).items[0].me, ""); // whose phone is nobody else's business
[ana, bo, cy].forEach((who) => who.ws.close());
console.log("chat OK");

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
