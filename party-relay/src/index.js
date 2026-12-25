import { DurableObject } from "cloudflare:workers";

/*
 * MeeTube party relay. It passes "what is playing, where, playing or paused" from a host to its guests;
 * every phone plays the video from YouTube itself.
 *
 * POST /new           -> { code, key }   the key makes its holder the host
 * GET  /room/CODE     -> WebSocket       host: "Authorization: Bearer <key>"; without it, a guest
 * GET  /j/CODE        -> the page a shared link opens, which hands over to the app
 *
 * Client sends:  {t:"ping",c}  {t:"state",videoId,music,title,artist,position,playing,speed} (host)  {t:"end"} (host)
 *                {t:"name",name,v,me,chat}   once, after connecting; v 2 can take the party over, me: this phone's own id, chat: it has the chat
 *                {t:"away",on}   a guest watches something else for now
 *                {t:"add",videoId,title,artist,music}  {t:"remove",id}  {t:"lock",on} (host)   the up next list
 * Server sends:  {t:"pong",c,s}  {t:"state",...,at}  {t:"people",n,host,names}  {t:"end"}
 *                {t:"host",on,key}   you are the host from now on, with this key; or no longer
 *                {t:"queue",open,items:[{id,videoId,title,artist,music,by,me}]}   open: guests may add
 * Chat, only for phones that said chat in "name":
 *   client sends:  {t:"say",text}  {t:"react",id,e}   e: one of REACTIONS, or "" to take it back
 *                  {t:"unsay",id}   one's own message, or any by the host
 *   server sends:  {t:"chat",you,items}   once, after "name"; you: this phone's number in the room
 *                  {t:"say",id,p,name,text,at,r}   p: who wrote it; r: {emoji: [who, ...]}   {t:"react",id,r}  {t:"unsay",id}
 * names: everyone's, "" for who gave none, the host first when `host` is true
 * position is ms at the server's clock `at`; a guest learns that clock from ping/pong.
 */
const LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no I, L, O, 0, 1
const CODE = /^[A-HJKMNP-Z2-9]{6}$/;
const MAX_PEOPLE = 50;
const MAX_MESSAGE = 2048;
const MAX_PER_10S = 40;
const CHECK_MS = 10 * 60 * 1000; // a room with nobody in it at two checks in a row is deleted
const HANDOVER_MS = 45 * 1000; // a host gone this long: the guest here longest goes on as the host
const MAX_QUEUE = 50;
const MAX_AGE_MS = 24 * 60 * 60 * 1000;
const MAX_CHAT = 60; // the last ones are kept for who joins late, until the party ends
const MAX_CHAT_PER_10S = 12;
const MAX_CHATTERS = 500; // phones with a number in one room
const REACTIONS = ["❤️", "😂", "🔥", "👍", "😮", "😢"];

function newCode() {
  let code = "";
  while (code.length < 6) {
    const byte = crypto.getRandomValues(new Uint8Array(1))[0];
    if (byte < 248) code += LETTERS[byte % 31]; // 248 = 31 * 8: every letter as likely
  }
  return code;
}

/** One line of at most 24 letters, without the marks that turn the text around it. */
function cleanName(name) {
  return [...String(name ?? "").replace(/[\p{Cc}\u200e\u200f\u2028-\u202e\u2066-\u2069]/gu, " ").trim()].slice(0, 24).join("");
}

/** At most 300 letters, without control characters and the marks that turn the text around it; no walls of empty lines. */
function cleanText(text) {
  const plain = String(text ?? "").replace(/\r\n?/g, "\n").replace(/[^\P{Cc}\n]|[\u2028-\u202e\u2066-\u2069]/gu, " ").replace(/\n\s*\n/g, "\n");
  return [...plain.trim()].slice(0, 300).join("").trim();
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    const ip = request.headers.get("CF-Connecting-IP") || "local";
    if (path === "/new" && request.method === "POST") {
      if (!(await env.NEW_LIMIT.limit({ key: ip })).success) return new Response("Slow down", { status: 429 });
      const key = crypto.randomUUID();
      for (let i = 0; i < 5; i++) {
        const code = newCode();
        if (await env.ROOMS.get(env.ROOMS.idFromName(code)).create(key)) return Response.json({ code, key });
      }
      return new Response("Try again", { status: 503 });
    }
    const [, kind, raw, extra] = path.split("/");
    const code = (raw || "").toUpperCase();
    if (extra !== undefined || !CODE.test(code)) return new Response("Not found", { status: 404 });
    if (kind === "j") return joinPage(code, request.headers.get("Accept-Language"));
    if (kind !== "room") return new Response("Not found", { status: 404 });
    if (request.headers.get("Upgrade") !== "websocket") return new Response("WebSocket only", { status: 426 });
    if (!(await env.JOIN_LIMIT.limit({ key: ip })).success) return new Response("Slow down", { status: 429 });
    return env.ROOMS.get(env.ROOMS.idFromName(code)).fetch(request);
  },
};

export class Room extends DurableObject {
  rates = new Map(); // socket -> [window start, count]; lost when the room sleeps, which is fine
  chatRates = new Map();

  async create(key) {
    if (await this.ctx.storage.get("key")) return false;
    const now = Date.now();
    await this.ctx.storage.put({ key, born: now, check: now + CHECK_MS });
    await this.ctx.storage.setAlarm(now + CHECK_MS);
    return true;
  }

  async fetch(request) {
    const key = await this.ctx.storage.get("key");
    if (!key) return new Response("No such party", { status: 404 });
    const auth = request.headers.get("Authorization");
    const host = auth === "Bearer " + key;
    // A host whose party a guest took over meanwhile is back: as a guest.
    const former = !!auth && !host && ((await this.ctx.storage.get("former")) ?? []).some((old) => auth === "Bearer " + old);
    if (auth && !host && !former) return new Response("Not the host", { status: 403 });
    if (!host && this.ctx.getWebSockets().length >= MAX_PEOPLE) return new Response("Party is full", { status: 409 });
    const state = this.state() ?? (await this.ctx.storage.get("state"));
    if (host) { // the host reconnecting: its dead socket goes
      for (const old of this.hosts()) old.close(4000, "Replaced");
      await this.ctx.storage.delete(["alone", "gone"]);
    }
    const queue = await this.queue();
    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server); // hibernates while quiet: free while idle
    server.serializeAttachment({ host, since: Date.now() });
    if (former) server.send('{"t":"host","on":false}');
    if (state) server.send(JSON.stringify(state));
    server.send(this.queueText(queue)); // whose is whose comes after its name
    if (!host && !this.hosts().length) await this.hostGone();
    this.people();
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, message) {
    if (typeof message !== "string" || message.length > MAX_MESSAGE) return ws.close(1009, "Too big");
    const now = Date.now();
    let rate = this.rates.get(ws);
    if (!rate || now - rate[0] > 10000) this.rates.set(ws, (rate = [now, 0]));
    if (++rate[1] > MAX_PER_10S) return ws.close(1008, "Too fast");
    let m;
    try {
      m = JSON.parse(message);
    } catch {
      return;
    }
    if (m?.t === "ping") return ws.send(JSON.stringify({ t: "pong", c: Number(m.c) || 0, s: now }));
    if (m?.t === "name") {
      const mine = ws.deserializeAttachment();
      if (mine?.named) return; // once: each name goes out to everyone
      const me = String(m.me ?? "").slice(0, 36);
      const known = { ...mine, named: true, name: cleanName(m.name), v: Number(m.v) || 1, me };
      ws.serializeAttachment(known);
      this.people();
      if (me && (await this.queue()).items.some((item) => item.me === me)) ws.send(this.queueText(this.list, me));
      if (m.chat && me) await this.enterChat(ws, me);
      return;
    }
    const mine = ws.deserializeAttachment() ?? {};
    if (m?.t === "away") return ws.serializeAttachment({ ...mine, away: !!m.on });
    if (m?.t === "add" || m?.t === "remove" || (m?.t === "lock" && mine.host)) return this.choose(m, mine);
    if (m?.t === "say" || m?.t === "react" || m?.t === "unsay") return this.chat(ws, m, mine, now);
    if (!mine.host) return; // guests only listen
    if (m?.t === "end") return this.end();
    if (m?.t !== "state" || !/^[\w-]{11}$/.test(m.videoId)) return;
    const state = {
      t: "state",
      videoId: m.videoId,
      music: !!m.music,
      title: String(m.title ?? "").slice(0, 120),
      artist: String(m.artist ?? "").slice(0, 120),
      position: Math.max(0, Math.round(Number(m.position) || 0)),
      playing: !!m.playing,
      speed: Math.min(4, Math.max(0.25, Number(m.speed) || 1)),
      at: now,
    };
    const before = this.state();
    ws.serializeAttachment({ ...mine, state }); // on the socket, not in storage: every 10 s, storage's free daily writes would run out
    this.tell(state, ws);
    if (before?.videoId === state.videoId) return;
    const queue = await this.queue(); // it plays now: off the list
    const at = queue.items.findIndex((item) => item.videoId === state.videoId);
    if (at >= 0) {
      queue.items.splice(at, 1);
      await this.saveQueue();
    }
  }

  async queue() {
    return (this.list ??= (await this.ctx.storage.get("queue")) ?? { open: true, items: [] });
  }

  /** Each phone's id goes to that phone alone: whoever has it could speak as its owner. */
  queueText({ open, items }, me) {
    return JSON.stringify({ t: "queue", open, items: items.map((item) => ({ ...item, me: me && item.me === me ? me : "" })) });
  }

  async saveQueue() {
    await this.ctx.storage.put("queue", this.list);
    for (const ws of this.open()) this.send(ws, this.queueText(this.list, ws.deserializeAttachment()?.me));
  }

  // The chat. Nothing of it is logged, and it goes with the room (end()).

  async said() {
    return (this.log ??= (await this.ctx.storage.get("chat")) ?? { next: 1, who: [], items: [] });
  }

  async enterChat(ws, me) {
    const log = await this.said();
    let you = log.who.indexOf(me);
    if (you < 0) {
      if (log.who.length >= MAX_CHATTERS) return;
      you = log.who.push(me) - 1;
      await this.ctx.storage.put("chat", log);
    }
    ws.serializeAttachment({ ...ws.deserializeAttachment(), p: you });
    this.send(ws, JSON.stringify({ t: "chat", you, items: log.items }));
  }

  async chat(ws, m, mine, now) {
    if (mine.p === undefined) return;
    let rate = this.chatRates.get(ws);
    if (!rate || now - rate[0] > 10000) this.chatRates.set(ws, (rate = [now, 0]));
    if (++rate[1] > MAX_CHAT_PER_10S) return;
    const log = await this.said();
    let out;
    if (m.t === "say") {
      const text = cleanText(m.text);
      if (!text) return;
      const item = { id: log.next++, p: mine.p, name: mine.name ?? "", text, at: now, r: {} };
      log.items.push(item);
      if (log.items.length > MAX_CHAT) log.items.shift();
      out = { t: "say", ...item };
    } else {
      const at = log.items.findIndex((item) => item.id === m.id);
      if (at < 0) return;
      const item = log.items[at];
      if (m.t === "unsay") {
        if (!mine.host && item.p !== mine.p) return;
        log.items.splice(at, 1);
        out = { t: "unsay", id: item.id };
      } else {
        if (m.e && !REACTIONS.includes(m.e)) return;
        for (const e of Object.keys(item.r)) { // one each
          item.r[e] = item.r[e].filter((p) => p !== mine.p);
          if (!item.r[e].length) delete item.r[e];
        }
        if (m.e) (item.r[m.e] ??= []).push(mine.p);
        out = { t: "react", id: item.id, r: item.r };
      }
    }
    // ponytail: one write for each message; batch them if the free daily writes ever run short
    await this.ctx.storage.put("chat", log);
    const text = JSON.stringify(out);
    for (const other of this.open()) if (other.deserializeAttachment()?.p !== undefined) this.send(other, text);
  }

  /** The up next list: everyone adds, unless the host keeps it to themselves; a guest removes their own. */
  async choose(m, mine) {
    const queue = await this.queue();
    if (m.t === "lock") {
      queue.open = !m.on;
    } else if (m.t === "remove") {
      const at = queue.items.findIndex((item) => item.id === m.id && (mine.host || (mine.me && item.me === mine.me)));
      if (at < 0) return;
      queue.items.splice(at, 1);
    } else {
      if (!mine.host && !queue.open) return;
      if (queue.items.length >= MAX_QUEUE || !/^[\w-]{11}$/.test(m.videoId)) return;
      if (queue.items.some((item) => item.videoId === m.videoId)) return;
      queue.items.push({
        id: crypto.randomUUID().slice(0, 8),
        videoId: m.videoId,
        title: String(m.title ?? "").slice(0, 120),
        artist: String(m.artist ?? "").slice(0, 120),
        music: !!m.music,
        by: mine.name ?? "",
        me: mine.me ?? "",
      });
    }
    await this.saveQueue();
  }

  hosts(gone) {
    return this.open().filter((ws) => ws !== gone && ws.deserializeAttachment()?.host);
  }

  /** Starts the wait after which a guest takes over. */
  async hostGone() {
    if (await this.ctx.storage.get("gone")) return;
    await this.ctx.storage.put("gone", Date.now());
    await this.ctx.storage.setAlarm(Math.min(Date.now() + HANDOVER_MS, (await this.ctx.storage.getAlarm()) ?? Infinity));
  }

  async handOver() {
    const next = this.open()
      .map((ws) => ({ ws, mine: ws.deserializeAttachment() }))
      .filter(({ mine }) => mine?.v >= 2 && !mine.away) // older apps can't lead
      .sort((a, b) => a.mine.since - b.mine.since)[0];
    if (!next) return;
    const { key: old, former = [] } = Object.fromEntries(await this.ctx.storage.get(["key", "former"]));
    const key = crypto.randomUUID();
    await this.ctx.storage.put({ key, former: [...former, old].slice(-20) });
    const state = await this.ctx.storage.get("state");
    next.ws.serializeAttachment({ ...next.mine, host: true, state });
    next.ws.send(JSON.stringify({ t: "host", on: true, key }));
    this.people();
  }

  /** What the host's socket said last. Its attachment holds at most 2 KB: titles are cut for that. */
  state(sockets = this.ctx.getWebSockets()) {
    return sockets.map((ws) => ws.deserializeAttachment()?.state).filter(Boolean).sort((a, b) => b.at - a.at)[0];
  }

  async webSocketClose(ws) {
    this.rates.delete(ws);
    this.chatRates.delete(ws);
    // Kept while the host is away, unless the room just ended.
    if (ws.deserializeAttachment()?.host && !this.hosts(ws).length && (await this.ctx.storage.get("key"))) {
      const state = this.state([ws]);
      if (state) await this.ctx.storage.put("state", state);
      await this.hostGone();
    }
    this.people(ws);
  }

  webSocketError(ws) {
    return this.webSocketClose(ws);
  }

  async alarm() {
    const now = Date.now();
    let { born, alone, gone, check } = Object.fromEntries(await this.ctx.storage.get(["born", "alone", "gone", "check"]));
    if (!born || now - born > MAX_AGE_MS) return this.end();
    if (gone && now >= gone + HANDOVER_MS) {
      await this.ctx.storage.delete("gone");
      gone = undefined;
      if (!this.hosts().length) await this.handOver();
    }
    if (!check || now >= check) {
      const anyone = this.open().length > 0; // guests alone keep it: the host's phone may only be asleep
      if (!anyone && alone) return this.end();
      if (anyone) await this.ctx.storage.delete("alone");
      else await this.ctx.storage.put("alone", true);
      if (!gone && anyone && !this.hosts().length) await this.ctx.storage.put("gone", (gone = now)); // nobody could take over then
      await this.ctx.storage.put("check", (check = now + CHECK_MS));
    }
    await this.ctx.storage.setAlarm(gone ? Math.min(check, gone + HANDOVER_MS) : check);
  }

  async end() {
    this.list = this.log = undefined;
    this.tell({ t: "end" });
    for (const ws of this.ctx.getWebSockets()) ws.close(1000, "Party over");
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
  }

  open() {
    return this.ctx.getWebSockets().filter((ws) => ws.readyState === WebSocket.OPEN);
  }

  people(gone) {
    const hosts = this.hosts(gone);
    const all = [...hosts, ...this.open().filter((ws) => ws !== gone && !hosts.includes(ws))];
    const names = all.map((ws) => ws.deserializeAttachment()?.name ?? "");
    this.tell({ t: "people", n: all.length, host: hosts.length > 0, names }, gone);
  }

  tell(message, except) {
    const text = JSON.stringify(message);
    for (const ws of this.open()) {
      if (ws !== except) this.send(ws, text);
    }
  }

  send(ws, text) {
    try {
      ws.send(text);
    } catch {} // it closed under us; webSocketClose counts it out
  }
}

const JOIN = { // title, invitation, open, get
  en: ["Join a MeeTube party", "You're invited to a MeeTube party", "Open in MeeTube", "Get MeeTube"],
  ru: ["Присоединиться к вечеринке MeeTube", "Вас пригласили на вечеринку MeeTube", "Открыть в MeeTube", "Скачать MeeTube"],
};

function joinPage(code, languages) {
  const lang = /^\s*ru\b/i.test(languages || "") ? "ru" : "en"; // the browser's first language
  const [title, invited, open, get] = JOIN[lang];
  return new Response(`<!doctype html><html lang="${lang}"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>${title}</title><style>:root{color-scheme:light dark}body{font:18px system-ui;text-align:center;padding:18vh 24px}
b{display:block;font-size:44px;letter-spacing:6px;margin:16px}a{display:inline-block;margin:12px;padding:14px 28px;border-radius:99px;background:#e33;color:#fff;text-decoration:none}
a+a{background:none;color:inherit;text-decoration:underline}</style>
<p>${invited}<b>${code}</b></p>
<a href="meetube://party/${code}">${open}</a><br><a href="https://github.com/yashoncode/meetube/releases/latest">${get}</a></html>`,
    { headers: { "Content-Type": "text/html;charset=utf-8", "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'" } });
}
