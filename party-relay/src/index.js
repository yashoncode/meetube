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
 *                {t:"name",name}   once, after connecting
 * Server sends:  {t:"pong",c,s}  {t:"state",...,at}  {t:"people",n,host,names}  {t:"end"}
 * names: everyone's, "" for who gave none, the host first when `host` is true
 * position is ms at the server's clock `at`; a guest learns that clock from ping/pong.
 */
const LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no I, L, O, 0, 1
const CODE = /^[A-HJKMNP-Z2-9]{6}$/;
const MAX_PEOPLE = 50;
const MAX_MESSAGE = 2048;
const MAX_PER_10S = 40;
const CHECK_MS = 10 * 60 * 1000; // a room without its host at two checks in a row is deleted
const MAX_AGE_MS = 24 * 60 * 60 * 1000;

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
    if (kind === "j") return joinPage(code);
    if (kind !== "room") return new Response("Not found", { status: 404 });
    if (request.headers.get("Upgrade") !== "websocket") return new Response("WebSocket only", { status: 426 });
    if (!(await env.JOIN_LIMIT.limit({ key: ip })).success) return new Response("Slow down", { status: 429 });
    return env.ROOMS.get(env.ROOMS.idFromName(code)).fetch(request);
  },
};

export class Room extends DurableObject {
  rates = new Map(); // socket -> [window start, count]; lost when the room sleeps, which is fine

  async create(key) {
    if (await this.ctx.storage.get("key")) return false;
    await this.ctx.storage.put({ key, born: Date.now() });
    await this.ctx.storage.setAlarm(Date.now() + CHECK_MS);
    return true;
  }

  async fetch(request) {
    const key = await this.ctx.storage.get("key");
    if (!key) return new Response("No such party", { status: 404 });
    const auth = request.headers.get("Authorization");
    if (auth && auth !== "Bearer " + key) return new Response("Not the host", { status: 403 });
    const host = !!auth;
    if (!host && this.ctx.getWebSockets().length >= MAX_PEOPLE) return new Response("Party is full", { status: 409 });
    const state = this.state() ?? (await this.ctx.storage.get("state"));
    if (host) { // the host reconnecting: its dead socket goes
      for (const old of this.ctx.getWebSockets("host")) old.close(4000, "Replaced");
      await this.ctx.storage.delete("alone");
    }
    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server, [host ? "host" : "guest"]); // hibernates while quiet: free while idle
    if (state) server.send(JSON.stringify(state));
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
      const name = cleanName(m.name);
      if (!name || mine?.name) return; // once: each name goes out to everyone
      ws.serializeAttachment({ ...mine, name });
      return this.people();
    }
    if (!this.ctx.getTags(ws).includes("host")) return; // guests only listen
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
    ws.serializeAttachment({ ...ws.deserializeAttachment(), state }); // on the socket, not in storage: every 10 s, storage's free daily writes would run out
    this.tell(state, ws);
  }

  /** What the host's socket said last. Its attachment holds at most 2 KB: titles are cut for that. */
  state(sockets = this.ctx.getWebSockets("host")) {
    return sockets.map((ws) => ws.deserializeAttachment()?.state).filter(Boolean).sort((a, b) => b.at - a.at)[0];
  }

  async webSocketClose(ws) {
    this.rates.delete(ws);
    const state = this.ctx.getTags(ws).includes("host") && this.state([ws]);
    // Kept while the host is away, unless the room just ended.
    if (state && (await this.ctx.storage.get("key"))) await this.ctx.storage.put("state", state);
    this.people(ws);
  }

  webSocketError(ws) {
    return this.webSocketClose(ws);
  }

  async alarm() {
    const { born, alone } = Object.fromEntries(await this.ctx.storage.get(["born", "alone"]));
    const hasHost = this.open("host").length > 0;
    if ((!hasHost && alone) || Date.now() - born > MAX_AGE_MS) return this.end();
    if (hasHost) await this.ctx.storage.delete("alone");
    else await this.ctx.storage.put("alone", true);
    await this.ctx.storage.setAlarm(Date.now() + CHECK_MS);
  }

  async end() {
    this.tell({ t: "end" });
    for (const ws of this.ctx.getWebSockets()) ws.close(1000, "Party over");
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
  }

  open(tag) {
    return this.ctx.getWebSockets(tag).filter((ws) => ws.readyState === WebSocket.OPEN);
  }

  people(gone) {
    const hosts = this.open("host").filter((ws) => ws !== gone);
    const all = [...hosts, ...this.open("guest").filter((ws) => ws !== gone)];
    const names = all.map((ws) => ws.deserializeAttachment()?.name ?? "");
    this.tell({ t: "people", n: all.length, host: hosts.length > 0, names }, gone);
  }

  tell(message, except) {
    const text = JSON.stringify(message);
    for (const ws of this.open()) {
      if (ws === except) continue;
      try {
        ws.send(text);
      } catch {} // it closed under us; webSocketClose counts it out
    }
  }
}

function joinPage(code) {
  return new Response(`<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Join a MeeTube party</title><style>:root{color-scheme:light dark}body{font:18px system-ui;text-align:center;padding:18vh 24px}
b{display:block;font-size:44px;letter-spacing:6px;margin:16px}a{display:inline-block;margin:12px;padding:14px 28px;border-radius:99px;background:#e33;color:#fff;text-decoration:none}
a+a{background:none;color:inherit;text-decoration:underline}</style>
<p>You're invited to a MeeTube party<b>${code}</b></p>
<a href="meetube://party/${code}">Open in MeeTube</a><br><a href="https://github.com/yashoncode/meetube/releases/latest">Get MeeTube</a></html>`,
    { headers: { "Content-Type": "text/html;charset=utf-8", "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'" } });
}
