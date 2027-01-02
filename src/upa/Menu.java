package upa;

import java.util.Set;
import lunalib.lunaSettings.LunaSettings;

/** The mod's page in LunaLib's settings menu. Only touched when LunaLib is enabled, so the mod runs without it. */
final class Menu {
    private Menu(){}
    /** Switches only the file has. LunaLib writes an error to the log each time it is asked for one it doesn't know. */
    // "leadership" is off and unlisted: leading a nation is being kept for its own update.
    static final Set<String> FILE_ONLY=Set.of("movement","coordinate","leadership");
    static void install(){Model.menu=key->FILE_ONLY.contains(key)?null:LunaSettings.getBoolean("upa_rebels","upa_"+key);}
}
