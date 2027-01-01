// Lets Eaglercraft players reach the Minecraft server through a secure wss:// address.
// A website with https may only talk to secure addresses, and a game server usually doesn't have one.
//
// Runs on Cloudflare Workers, the free plan is enough. Under Settings > Variables it needs:
//   SERVER  http://<a domain name that points at the server>:<port>   (an IP address doesn't work here)
//   SECRET  the same text as in eagler_forwarding.secret on the server

export default {
  async fetch(request, env) {
    const connect = (headers) => {
      headers.set("X-Eagler-Secret", env.SECRET);
      // Cloudflare removes the usual X-Real-IP, so it goes by another name.
      headers.set("X-Player-IP", request.headers.get("CF-Connecting-IP"));
      return fetch(env.SERVER, { headers });
    };
    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") return connect(new Headers(request.headers));

    // Somebody opened the address as a website, so tell them if the server can be reached.
    let online = false;
    try {
      const { webSocket } = await connect(new Headers({ Upgrade: "websocket" }));
      if (webSocket) {
        online = true;
        webSocket.accept();
        webSocket.close();
      }
    } catch {
      // It stays offline.
    }
    return new Response("This address is for Eaglercraft. Add it as a server under Multiplayer.\n\n"
      + (online ? "The server is online." : "The server can't be reached right now."));
  },
};
