package app.retrolauncher.club

import app.retrolauncher.club.RaConsoles.Region
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ConsoleRegionTest {
    @After
    fun reset() {
        RaConsoles.region = Region.NORTH_AMERICA
    }

    @Test
    fun `device countries pick a region`() {
        assertEquals(Region.NORTH_AMERICA, Region.ofCountry("US"))
        assertEquals(Region.NORTH_AMERICA, Region.ofCountry("ca"))
        assertEquals(Region.JAPAN, Region.ofCountry("JP"))
        assertEquals(Region.EUROPE, Region.ofCountry("GB"))
        assertEquals(Region.EUROPE, Region.ofCountry("FR"))
        assertEquals(Region.EUROPE, Region.ofCountry("AU"))
        assertEquals(Region.EUROPE, Region.ofCountry(""))
    }

    private fun full(id: Int, region: Region) = RaConsoles.names(id, region)?.full
    private fun short(id: Int, region: Region) = RaConsoles.names(id, region)?.short

    @Test
    fun `names follow the region`() {
        assertEquals("Sega Genesis", full(RaConsoles.MEGA_DRIVE, Region.NORTH_AMERICA))
        assertEquals("Genesis", short(RaConsoles.MEGA_DRIVE, Region.NORTH_AMERICA))
        assertEquals("Sega Mega Drive", full(RaConsoles.MEGA_DRIVE, Region.EUROPE))
        assertEquals("TurboGrafx-16", full(RaConsoles.PC_ENGINE, Region.NORTH_AMERICA))
        assertEquals("TG-16", short(RaConsoles.PC_ENGINE, Region.NORTH_AMERICA))
        assertEquals("PC Engine", full(RaConsoles.PC_ENGINE, Region.EUROPE))
        assertEquals("Sega CD", full(RaConsoles.SEGA_CD, Region.NORTH_AMERICA))
        assertEquals("Mega-CD", short(RaConsoles.SEGA_CD, Region.JAPAN))
        assertEquals("Super Famicom", full(RaConsoles.SUPER_NINTENDO, Region.JAPAN))
        assertEquals("SFC", short(RaConsoles.SUPER_NINTENDO, Region.JAPAN))
        assertEquals("SNES", short(RaConsoles.SUPER_NINTENDO, Region.EUROPE))
        assertEquals("Super Nintendo", full(RaConsoles.SUPER_NINTENDO, Region.EUROPE))
        assertEquals("PlayStation", full(RaConsoles.PLAYSTATION, Region.JAPAN))
    }

    @Test
    fun `every console has a short name and a full name`() {
        val c = RaConsoles.fromTitle("Metroid Fusion (GBA)")!!
        assertEquals("GBA", c.shortName)
        assertEquals("Game Boy Advance", c.fullName)
        val snes = RaConsoles.fromTitle("Super Metroid (SNES)")!!
        assertEquals("SNES", snes.shortName)
        assertEquals("Super Nintendo", snes.fullName)
    }

    @Test
    fun `a title's console is named for the region, whichever label the club used`() {
        RaConsoles.region = Region.NORTH_AMERICA
        assertEquals("TurboGrafx-16", RaConsoles.fromTitle("Bonk's Adventure (PCE)")?.fullName)
        assertEquals("Genesis", RaConsoles.fromTitle("Gunstar Heroes (MD)")?.shortName)
        RaConsoles.region = Region.EUROPE
        assertEquals("PC Engine", RaConsoles.fromTitle("Bonk's Adventure (TG16)")?.fullName)
        assertEquals("Mega Drive", RaConsoles.fromTitle("Gunstar Heroes (Genesis)")?.shortName)
        assertEquals("PC Engine CD", RaConsoles.fromTitle("Ys Book I & II (PCECD)")?.fullName)
    }

    @Test
    fun `unnamed consoles fall back to the label`() {
        assertEquals("Wii U", RaConsoles.fromTitle("Game (Wii U)")?.shortName)
        assertEquals("Wii U", RaConsoles.fromTitle("Game (Wii U)")?.fullName)
    }
}
