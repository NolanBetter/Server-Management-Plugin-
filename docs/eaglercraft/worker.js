// Lets Eaglercraft players reach the Minecraft server through a secure wss:// address.
// A website with https may only talk to secure addresses, and a game server usually doesn't have one.
//
// Runs on Cloudflare Workers, the free plan is enough. Under Settings > Variables it needs:
//   SERVER  http://<a domain name that points at the server>:<port>   (an IP address doesn't work here)
//   SECRET  the same text as in eagler_forwarding.secret on the server

export default {
  async fetch(request, env) {
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return new Response("This address is for Eaglercraft. Add it as a server under Multiplayer.");
    }
    const headers = new Headers(request.headers);
    headers.set("X-Eagler-Secret", env.SECRET);
    headers.set("X-Real-IP", request.headers.get("CF-Connecting-IP"));
    return fetch(env.SERVER, { headers });
  },
};
