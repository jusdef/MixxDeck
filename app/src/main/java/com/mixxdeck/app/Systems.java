package com.mixxdeck.app;

import java.util.*;

/** System definitions: folder aliases (ES-DE style), extensions, libretro cores, standalone emulators. */
public class Systems {
    public static class Sys {
        public final String id, name;
        public final String[] aliases, exts, cores, standalone; // standalone: "Label|package"
        public final String note;
        Sys(String id, String name, String aliases, String exts, String cores, String standalone, String note) {
            this.id = id; this.name = name;
            this.aliases = aliases.split(",");
            this.exts = exts.split(",");
            this.cores = cores.isEmpty() ? new String[0] : cores.split(",");
            this.standalone = standalone.isEmpty() ? new String[0] : standalone.split(";");
            this.note = note;
        }
    }

    public static final List<Sys> ALL = new ArrayList<>();
    public static final Map<String, Sys> BY_ALIAS = new HashMap<>();
    public static final Map<String, Sys> BY_ID = new HashMap<>();

    /** Folder-name lookup tolerant of spaces, underscores and hyphens:
        "PS Vita", "ps_vita" and "psvita" all match. */
    public static Sys byAlias(String folder) {
        if (folder == null) return null;
        return BY_ALIAS.get(folder.toLowerCase(Locale.US).replaceAll("[\\s_\\-]", ""));
    }

    private static void add(Sys s) {
        ALL.add(s); BY_ID.put(s.id, s);
        for (String a : s.aliases) BY_ALIAS.put(a.trim().toLowerCase(Locale.US).replaceAll("[\\s_\\-]", ""), s);
    }

    static {
        add(new Sys("nes","NES","nes,famicom,fc","nes,zip,7z","fceumm,mesen,nestopia,quicknes","",""));
        add(new Sys("snes","Super Nintendo","snes,sfc,superfamicom","sfc,smc,zip,7z","snes9x,bsnes,bsnes_hd_beta,snes9x2010","",""));
        add(new Sys("gb","Game Boy","gb,gameboy","gb,zip,7z","gambatte,sameboy,gearboy","",""));
        add(new Sys("gbc","Game Boy Color","gbc,gameboycolor","gbc,gb,zip,7z","gambatte,sameboy,gearboy","",""));
        add(new Sys("gba","Game Boy Advance","gba,gameboyadvance","gba,zip,7z","mgba,gpsp,vba_next","",""));
        add(new Sys("n64","Nintendo 64","n64,nintendo64","n64,z64,v64,zip,7z","mupen64plus_next,parallel_n64","Mupen64Plus FZ|org.mupen64plusae.v3.fzurita",""));
        add(new Sys("gc","GameCube","gc,gamecube,ngc","iso,gcm,rvz,ciso,wbfs,zip","dolphin","Dolphin|org.dolphinemu.dolphinemu","Standalone Dolphin strongly preferred over the libretro core."));
        add(new Sys("wii","Wii","wii","iso,wbfs,rvz,ciso","dolphin","Dolphin|org.dolphinemu.dolphinemu","Standalone Dolphin strongly preferred over the libretro core."));
        add(new Sys("nds","Nintendo DS","nds,ds,nintendods","nds,zip,7z","melonds,desmume,desmume2015","melonDS|me.magnum.melonds;melonDS Nightly|me.magnum.melonds.nightly;DraStic|com.dsemu.drastic",""));
        add(new Sys("3ds","Nintendo 3DS","3ds,n3ds","3ds,cia,cci,cxi,zip,7z","citra,citra2018","Azahar|org.azahar_emu.azahar;Citra|org.citra.citra_emu","Standalone Azahar/Citra preferred. Games must be decrypted dumps from your own console."));
        add(new Sys("genesis","Genesis / Mega Drive","genesis,megadrive,md,smd","md,bin,gen,smd,zip,7z","genesis_plus_gx,picodrive,blastem","",""));
        add(new Sys("segacd","Sega CD","segacd,megacd","cue,chd,iso,bin","genesis_plus_gx,picodrive","","BIOS from your own console required by the core."));
        add(new Sys("saturn","Sega Saturn","saturn,segasaturn","cue,chd,iso,bin,mdf","beetle_saturn,kronos,yabause","","BIOS from your own console required by the core."));
        add(new Sys("dreamcast","Dreamcast","dreamcast,dc","chd,gdi,cdi,cue,iso","flycast","Flycast|io.recompiled.flycast",""));
        add(new Sys("psx","PlayStation","psx,ps1,playstation","cue,chd,iso,bin,pbp,m3u,img","pcsx_rearmed,beetle_psx,beetle_psx_hw,swanstation","DuckStation|com.duckstation.duckstation","BIOS from your own console recommended."));
        add(new Sys("ps2","PlayStation 2","ps2,playstation2","iso,chd,cso,bin,mdf","play,pcsx2","NetherSX2 / AetherSX2|xyz.aethersx2.android","Standalone NetherSX2/AetherSX2 strongly preferred. BIOS from your own PS2 required."));
        add(new Sys("psp","PSP","psp,playstationportable","iso,cso,pbp,chd","ppsspp","PPSSPP Duo|org.ppsspp.ppssppduo;PPSSPP|org.ppsspp.ppsspp;PPSSPP Gold|org.ppsspp.ppssppgold","PPSSPP Duo (dual-screen) or standalone PPSSPP preferred; the libretro core works if installed."));
        add(new Sys("arcade","Arcade","arcade,mame,fbneo,fba,cps1,cps2,cps3,neogeo","zip,7z","fbneo,mame,mame2003_plus,mame2010","","ROM sets must match the core's expected set version."));
        add(new Sys("tg16","TurboGrafx-16 / PC Engine","tg16,pcengine,pce","pce,cue,chd,iso,zip","mednafen_pce,mednafen_pce_fast,beetle_pce","",""));
        add(new Sys("atari2600","Atari 2600","atari2600,a2600,2600","a26,bin,zip","stella,stella2014","",""));
        add(new Sys("atari7800","Atari 7800","atari7800,a7800,7800","a78,bin,zip","prosystem","",""));
        add(new Sys("sms","Master System","mastersystem,sms,markiii","sms,bin,zip,7z","genesis_plus_gx,picodrive,smsplus","",""));
        add(new Sys("gamegear","Game Gear","gamegear,gg","gg,bin,zip,7z","genesis_plus_gx,gearsystem,smsplus","",""));
        add(new Sys("wonderswan","WonderSwan","wonderswan,ws,wsc","ws,wsc,zip","mednafen_wswan,beetle_wswan","",""));
        add(new Sys("ngp","Neo Geo Pocket","ngp,ngpc,neogeopocket","ngp,ngc,zip","mednafen_ngp,beetle_ngp","",""));
        add(new Sys("vb","Virtual Boy","virtualboy,vb","vb,zip","mednafen_vb,beetle_vb","",""));
        add(new Sys("dos","DOS","dos,pc","zip,conf,exe,bat,iso","dosbox_pure,dosbox_core","",""));
        add(new Sys("amiga","Amiga","amiga","adf,ipf,hdf,lha,zip,uae","puae,puae2021","","Kickstart ROMs from your own Amiga required by the core."));
        add(new Sys("atari5200","Atari 5200","atari5200,a5200,5200","a52,bin,zip","atari800","","BIOS from your own console required by the core."));
        add(new Sys("sega32x","Sega 32X","sega32x,32x","32x,bin,zip,7z","picodrive,genesis_plus_gx","",""));
        add(new Sys("psvita","PS Vita","psvita,vita,playstationvita","vpk,zip,7z","","Vita3K|org.vita3k.emulator","Standalone Vita3K. Games are folders/VPKs dumped from your own Vita; pick Vita3K or any installed app in Settings."));
        add(new Sys("xbox","Xbox","xbox,ogxbox,xboxoriginal","iso,xiso,zip,7z","","HakuX|com.rfandango.haku_x;HakuX-Advanced|com.rfandango.haku_x.themes;X1 BOX|com.izzy2lost.x1box","Standalone HakuX preferred. Original Xbox, not 360."));
        add(new Sys("xbox360","Xbox 360","xbox360,x360","iso,zip,7z","","","HakuX is original Xbox, not 360. Pick any installed app in Settings if you use one for 360."));
        add(new Sys("gameandwatch","Game & Watch","gameandwatch,gw,gamewatch","mgw,zip","gw","",""));
        add(new Sys("pico8","PICO-8","pico8,pico","p8,png,zip","retro8","","PICO-8 carts; standalone PICO-8 needs your own licensed copy."));
        add(new Sys("sg1000","SG-1000","sg1000,sg","sg,bin,zip,7z","genesis_plus_gx,gearcoleco","",""));
        add(new Sys("atomiswave","Atomiswave","atomiswave,awave","zip,7z,chd","flycast","","BIOS from your own board required by the core."));
        add(new Sys("naomi","Naomi","naomi","zip,7z,chd","flycast","","BIOS from your own board required by the core."));
        add(new Sys("neogeocd","Neo Geo CD","neogeocd,ngcd","cue,chd,iso","neocd","","BIOS from your own console required by the core."));
        add(new Sys("tgcd","TurboGrafx-CD","turbografxcd,tgcd,pcecd,pcenginecd","cue,chd,iso","mednafen_pce_fast,mednafen_pce","","BIOS from your own console required by the core."));
        add(new Sys("pcfx","PC-FX","pcfx","cue,chd,iso","mednafen_pcfx","","BIOS from your own console required by the core."));
        add(new Sys("fds","Famicom Disk System","fds,famicomdisksystem","fds,zip","fceumm,nestopia","","BIOS from your own console required by the core."));
        add(new Sys("colecovision","ColecoVision","colecovision,coleco","col,bin,zip,7z","gearcoleco,bluemsx","","BIOS from your own console required by the core."));
        add(new Sys("intellivision","Intellivision","intellivision","int,bin,rom,zip","freeintv","","BIOS from your own console required by the core."));
        add(new Sys("lynx","Atari Lynx","lynx,atarilynx","lnx,zip","mednafen_lynx,handy","","BIOS from your own console required by the core."));
        add(new Sys("jaguar","Atari Jaguar","jaguar,atarijaguar","j64,jag,rom,zip","virtualjaguar","",""));
        add(new Sys("3do","3DO","3do","iso,cue,chd","opera","","BIOS from your own console required by the core."));
        add(new Sys("msx","MSX","msx,msx2","rom,dsk,cas,zip","bluemsx,fmsx","","BIOS from your own computer required by the core."));
        add(new Sys("zxspectrum","ZX Spectrum","zxspectrum,spectrum,zx","tzx,tap,z80,sna,zip","fuse","",""));
        add(new Sys("vectrex","Vectrex","vectrex","vec,bin,zip","vecx","",""));
        add(new Sys("pokemonmini","Pokemon Mini","pokemonmini,pokemini","min,zip","pokemini","","BIOS from your own console required by the core."));
        add(new Sys("tic80","TIC-80","tic80,tic","tic,zip","tic80","",""));
        add(new Sys("scummvm","ScummVM","scummvm","scummvm,zip","scummvm","",""));
        add(new Sys("neogeo","Neo Geo","neogeo,aes,mvs","zip,7z","fbneo","","BIOS from your own console required by the core."));
        add(new Sys("ps3","PlayStation 3","ps3,playstation3","iso,pkg,zip,7z","","","No mature Android emulator yet; pick any installed app in Settings."));
        add(new Sys("switch","Nintendo Switch","switch,nswitch","nsp,xci,zip","","","Pick any installed app in Settings; keys/firmware from your own console."));
        add(new Sys("wiiu","Wii U","wiiu","wua,wux,iso,zip","","","Pick any installed app in Settings."));
        add(new Sys("atarist","Atari ST","atarist,st","st,msa,zip","hatari","","TOS ROM from your own computer required by the core."));
        add(new Sys("amstradcpc","Amstrad CPC","amstradcpc,cpc","dsk,cdt,zip","cap32","",""));
        add(new Sys("apple2","Apple II","apple2,appleii","dsk,woz,po,zip","applewin","",""));
        add(new Sys("x68000","Sharp X68000","x68000,sharp68000","dim,xdf,zip","px68k","","BIOS from your own computer required by the core."));
        add(new Sys("pc98","PC-98","pc98,necpc98","hdi,fdi,d88,zip","np2kai","","BIOS from your own computer required by the core."));
        add(new Sys("cdi","Philips CD-i","cdi,philipscdi","cue,chd,iso","same_cdi","","BIOS from your own console required by the core."));
        add(new Sys("channelf","Channel F","channelf,fairchild","bin,zip","freechaf","",""));
        add(new Sys("odyssey2","Odyssey 2","odyssey2,videopac","bin,zip","o2em","","BIOS from your own console required by the core."));
        add(new Sys("supervision","Supervision","supervision","sv,bin,zip","potator","",""));
        add(new Sys("megaduck","Mega Duck","megaduck","bin,zip","sameduck","",""));
        add(new Sys("arduboy","Arduboy","arduboy","hex,arduboy,zip","arduous","",""));
        add(new Sys("easyrpg","EasyRPG","easyrpg,rpgmaker","zip","easyrpg","",""));
        add(new Sys("openbor","OpenBOR","openbor","pak,zip","","","Pick any installed app in Settings."));
        add(new Sys("mame","MAME","mame","zip,7z,chd","mame","",""));
        add(new Sys("cps1","CPS-1","cps1","zip,7z","fbneo","",""));
        add(new Sys("cps2","CPS-2","cps2","zip,7z","fbneo","",""));
        add(new Sys("cps3","CPS-3","cps3","zip,7z,chd","fbneo","",""));
        add(new Sys("segamodel2","Sega Model 2","segamodel2,model2","zip,7z","","","Pick any installed app in Settings."));
        add(new Sys("segamodel3","Sega Model 3","segamodel3,model3","zip,7z","","Supermodel|com.supermodel3.emulator","Pick Supermodel or any installed app in Settings."));
        add(new Sys("stv","Sega ST-V","stv,segastv","zip,7z,chd","mednafen_saturn","","BIOS from your own board required by the core."));
        add(new Sys("chihiro","Sega Chihiro","chihiro","zip,7z,chd","flycast","","BIOS from your own board required by the core."));
        add(new Sys("triforce","Triforce","triforce","iso,zip","","","Pick any installed app in Settings."));
        add(new Sys("c64","Commodore 64","c64,commodore64","d64,t64,prg,crt,zip","vice_x64,vice_x64sc","",""));
    }

    /** RetroArch variants in preference order. */
    public static final String[][] RETROARCH_VARIANTS = {
        {"com.retroarch.aarch64", "RetroArch (64-bit)"},
        {"com.retroarch", "RetroArch"},
        {"com.retroarch.ra32", "RetroArch (32-bit)"},
    };
}
