package ru.gml.gmlbridge.mixin;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinDomainPolicyTest {
    @AfterEach
    void cleanUp() {
        System.clearProperty("gmlbridge.authlib.skinDomains");
    }

    @Test
    void allowsTheGmlSkinHostAndLocalBridge() {
        SkinDomainPolicy.addDomains(List.of("https://launcher.inspirato-official.ru",
                "launcher.inspirato-official.ru", ".launcher.inspirato-official.ru"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "https://launcher.inspirato-official.ru/api/v1/textures/skins/abc"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "https://cdn.launcher.inspirato-official.ru/skin.png"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "http://127.0.0.1:37130/gmlbridge/skin/skin-abc.png"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "http://localhost:37130/gmlbridge/skin/skin-abc.png"));
    }

    @Test
    void keepsMojangRulesAndBlockedDomains() {
        assertNull(SkinDomainPolicy.check("https://textures.minecraft.net/texture/abc"));
        assertEquals(Boolean.FALSE, SkinDomainPolicy.check("https://bugs.mojang.com/x"));
        assertEquals(Boolean.FALSE, SkinDomainPolicy.check("https://education.minecraft.net/x"));
        assertNull(SkinDomainPolicy.check("ftp://launcher.inspirato-official.ru/x"));
        assertNull(SkinDomainPolicy.check("not a url"));
    }
}
