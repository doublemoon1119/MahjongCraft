# Commands

Commands for players and server administrators of the MahjongCraft Minecraft mod. Most of them can also be done with the
buttons on the screens. Press `Tab` while typing to complete a command; the tooltips show what each choice means.

- `/mahjongcraft` commands run on the server.
- `/mahjongcraft_client` commands run in your own game. They change your own settings and open screens.
- `<…>` is a value to fill in, and `[…]` can be left out.

## Rooms

| Command | What it does |
| --- | --- |
| `/mahjongcraft room join <table>` | Joins the room of a nearby table. |
| `/mahjongcraft room leave <table>` | Leaves the room of a nearby table. |
| `/mahjongcraft room ready` | Switches between ready and not ready. |
| `/mahjongcraft room start` | Starts the match (host only). |
| `/mahjongcraft room config` | Shows the settings of the room. |
| `/mahjongcraft room config rule <rule>` | Changes the rule (host only). Thinking time and spectating stay as they are; the rest starts from the defaults of the new rule. |
| `/mahjongcraft room config variant <variant>` | Changes the variant of the rule, such as `washizu` in riichi mahjong (host only). |
| `/mahjongcraft room config set <setting>` | Explains a setting and lists its values. |
| `/mahjongcraft room config set <setting> <value>` | Changes a setting (host only). |
| `/mahjongcraft room config reset` | Resets the settings to the defaults of the rule and keeps the variant (host only). |
| `/mahjongcraft room ai add [strategy]` | Adds an AI player (host only). |
| `/mahjongcraft room ai strategy <player> <strategy>` | Changes how an AI player plays (host only). |
| `/mahjongcraft room invite <player>` | Invites an online player to the room (host only). They get a chat message with a button to join. |
| `/mahjongcraft room kick <player>` | Removes a player from the room (host only). A removed player cannot rejoin until the host allows or invites them. |
| `/mahjongcraft room allow <player>` | Lets a removed player rejoin (host only). They are not put back into the room. |
| `/mahjongcraft room allow all` | Lets every removed player rejoin (host only). |

The settings can only be changed before the match starts. The values depend on the setting:

- `on` or `off`, such as `set allow_open_tanyao off`
- a number, such as `set initial_score 30000`
- one of the options, such as `set game_length east`
- for settings with several choices, every option you want, separated by spaces

`none` stands for no value or no option where a setting allows it.

## Playing

| Command | What it does |
| --- | --- |
| `/mahjongcraft game hand` | Shows your hand, melds and possible actions, and the choice the rules are asking for. |
| `/mahjongcraft game discard <tile>` | Discards a tile. |
| `/mahjongcraft game action <action> [tiles]` | Takes an action, such as a call or a win. |
| `/mahjongcraft game decide <option>` | Answers a choice of the rules, such as the void suit in Sichuan mahjong. |
| `/mahjongcraft game decide <tile> <tile> …` | Selects tiles for a choice of the rules, such as the three tiles to exchange. |
| `/mahjongcraft game decide confirm` | Confirms when the rules only ask for a confirmation, or selects no tiles when that is allowed. |

`game decide` answers the choice that is open when you send it.

Tiles are written as in `5m`. When you hold several copies of a tile, the others are `5m_2`, `5m_3` and so on.

## Your own settings and screens

| Command | What it does |
| --- | --- |
| `/mahjongcraft_client config screen` | Opens the client settings. |
| `/mahjongcraft_client config show` | Lists the client settings in the chat. Hover over a category to see its values. |
| `/mahjongcraft_client config reload` | Reads the client settings file again. |
| `/mahjongcraft_client config set <setting>` | Shows a client setting and the values it accepts. |
| `/mahjongcraft_client config set <setting> <value>` | Changes a client setting, such as `set mouse_mode_zoom 90` or `set choice_sound off`. |
| `/mahjongcraft_client server_config screen` | Opens the server settings. Needs the same permission as `/mahjongcraft config`. |
| `/mahjongcraft_client room_config screen` | Opens the settings of the room you are in. |
| `/mahjongcraft_client theme screen` | Opens the theme screen. |
| `/mahjongcraft_client theme set <theme>` | Changes the theme. |
| `/mahjongcraft_client theme set default` | Goes back to the default look. |
| `/mahjongcraft_client hud_layout screen` | Opens the editor for the positions of the HUD panels. |
| `/mahjongcraft_client label on\|off\|toggle` | Shows or hides the labels in the corner of the tiles. |
| `/mahjongcraft_client hand_sort on\|off\|toggle` | Turns automatic hand sorting on or off. |
| `/mahjongcraft_client automatic_control <control> on\|off\|toggle` | Switches one of the automatic actions, such as declaring wins. |
| `/mahjongcraft_client mouse_mode on\|off\|toggle` | Enters or leaves Mouse Mode, like its key. |
| `/mahjongcraft_client guide screen` | Opens the guide. |
| `/mahjongcraft_client handbook screen` | Opens the handbook. |
| `/mahjongcraft_client catalogue screen` | Opens the rule catalogue. |
| `/mahjongcraft_client history screen` | Opens the match history. |
| `/mahjongcraft_client statistics screen` | Opens your match data. |

The positions of the HUD panels cannot be changed with `config set`. Drag them in the HUD layout editor instead.

## Server administration

These commands need permission level 2 and also work from the server console. The owner of a single-player world can use
`/mahjongcraft config` without cheats.

| Command | What it does |
| --- | --- |
| `/mahjongcraft table list` | Lists the running matches with their position, dimension, rule, round and players. |
| `/mahjongcraft table abort <table>` | Aborts the match at a table at once. Nothing is scored, and the players return to the room. |
| `/mahjongcraft config show` | Shows the server settings. |
| `/mahjongcraft config reload` | Reads the server settings file again. |
| `/mahjongcraft config set <setting>` | Explains a server setting and lists the values it accepts. |
| `/mahjongcraft config set <setting> <value>` | Changes a server setting, such as `set inactive-players.rounds 3`. |
| `/mahjongcraft history status` | Shows the state of the match history database. |
| `/mahjongcraft history retry` | Connects to the match history database again. |
| `/mahjongcraft history storage` | Shows how much space the match history uses. |
| `/mahjongcraft history cleanup preview` | Shows what a cleanup would delete, without deleting it. |
| `/mahjongcraft history cleanup run` | Deletes old match history. It checks again what to delete, so the result can differ from an earlier preview. |

`<setting>` in `config set` is the section and the name in the server settings file, such as `history.max-matches`.
The command changes only that value in the file and keeps your comments, except comments inside a list that it
replaces. For `rules.selectable`, write the rules separated by spaces, or `all`. Changes that delete match history or
stop recording it need `confirm` at the end. If you edited the file yourself, run `config reload` first. The same
settings are in the handbook under Server Settings, for players with the permission.

`<table>` in `table abort` is the position of the table, such as `120_64_-35`. A table outside the Overworld starts with
its dimension, such as `minecraft:the_nether/120_64_-35`, and a table whose position is unknown is named by the ID that
`table list` shows. The table does not have to be loaded. The command aborts the match that is running there when you
send it.
