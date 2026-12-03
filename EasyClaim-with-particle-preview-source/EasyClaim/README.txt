EasyClaim 1.0.0
Minecraft Java / Paper 1.21.11

Build:
1. Install JDK 21 and Maven.
2. Open this folder as a Maven project in IntelliJ IDEA.
3. Run Maven goal: package
4. The plugin jar will be in target/EasyClaim-1.0.0.jar

Install:
1. Stop your Paper server.
2. Put EasyClaim-1.0.0.jar into the server's plugins folder.
3. Start the server.

Commands:
 /wand
 /claim <name>
 /addmember <region> <player>
 /removemember <region> <player>
 /delregion <region>
 /regions
 /pvp <region> <on|off>

Notes:
- Selection: left-click block = point 1; right-click block = point 2.
- Claims cannot overlap.
- PvP is off by default inside claims.
- Selection preview: cyan particles outline the selected cuboid for the selecting player only. The preview appears after both points are selected and clears after /claim.
- Admin permission: easyclaim.admin (default: OP).

This is an initial version. Test it on a separate copy of your world before using it on a live server.
