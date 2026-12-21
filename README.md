<p align="center">
  <img src="assets/banner.png" alt="Banner for Play Protect" width="100%" />
</p>

# What is Play Protect?

Play Protect lets you route traffic through Play Hosting's infrastructure for your personal singleplayer world or dedicated server, letting your friends join your world without having to open any ports and not leaking your IP address.

Your friends don't even need to have the mod to play on your server, only you do!

# Setup Guide

Setting up Play Protect is easy! Download the jar for your platform of choice, and place it in your plugins/mods folder.

On modded clients running single-player worlds, press escape with the mod active, and then press the Play Hosting logo. Then copy the IP and send it to your friends, and they will be able to connect! It's that simple.

On servers (Paper, Velocity, BungeeCord, or Fabric/NeoForge dedicated servers), add the plugin or mod to your server, then run:

- `/tunnel start` to start the tunnel
- `/tunnel stop` to stop the tunnel (it'll remember your previous tunnel name)
- `/tunnel console` to get a link to manage the tunnel
- `/tunnel token <token>` to switch to an existing tunnel by its token (run it from the console, since servers log the commands players send)
- `/tunnel` to see the tunnel information

All settings (`apiUrl`, the tunnel's `token`, and whether it is `enabled`) are stored in `.play/data.json` in the server's working directory.

## Simple Voice Chat

If [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) (2.6.13 or newer) is installed, its voice traffic is tunnelled too. Players joining through the tunnel are automatically told to send voice to the tunnel's address, so there's no need to open the voice chat port or change `voice_host`.

## Adding Custom Domains

Adding a custom domain to your Play Protect tunnel is simple.

- First, link your tunnel to our [Play Protect dashboard](https://tunnel.play.hosting/); this also means your tunnel won't be deleted after 14 days, as it is by default.
- Then, click the Settings tab and look for the section titled "Custom Domain." Enter the domain you want to use, add the TXT record to verify ownership, then click the Verify Domain button.
- After that, you'll receive a CNAME record to add to your domain, which allows players to connect through that address.

## Permissions

On Paper, `play.protect.*` grants every tunnel command. Each subcommand has its own permission: `play.protect.status` (required by all of them), `play.protect.start`, `play.protect.stop`, `play.protect.console`, `play.protect.reconnect`, `play.protect.reset`, `play.protect.reload`, and `play.protect.token`. On modded dedicated servers, `/tunnel` requires operator level 3 (so just /op).

# How It Works

Under the hood, Play Protect is a TCP tunneling plugin/mod for Minecraft, letting us do all the work of handling DDoS attacks and routing for your Minecraft server.

It supports singleplayer worlds, self-hosted servers, proxies, and third-party hosted servers, protecting you along with your playerbase's IP addresses.

Play Protect leverages the same DDoS Protection used by large servers such as Hoplite, Wynncraft, DonutSMP, Manacube, Lifesteal, Origin Realms, and Mineplex.

40+ Points of Presence across 21 locations in 6 continents, with up to 400Tbps of bandwidth capacity.

# What is a DDoS Attack?

A DDoS attack is when an attacker sends a lot of malicious internet traffic to your home or server, in an attempt to overload your internet connection and disconnect you.

Play Protect eliminates this risk by masking your IP address and tunneling all your traffic through Donut Shield.

## Contributing

You'll need Java 25.

```sh
./gradlew build
```

- Test the plugin with `./gradlew :paper:runServer`
- Keep pull requests focused on one change
- Match the style of the surrounding code
- If you are going to contribute please avoid sending in junk AI-generated PR's.

## License

[AGPL-3.0](LICENSE)
