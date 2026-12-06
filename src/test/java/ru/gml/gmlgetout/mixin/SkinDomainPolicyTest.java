package ru.gml.gmlgetout.mixin;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinDomainPolicyTest {
    @AfterEach
    void cleanUp() {
        System.clearProperty("gmlgetout.authlib.skinDomains");
    }

    @Test
    void allowsTheGmlSkinHostAndLocalBridge() {
        SkinDomainPolicy.addDomains(List.of("https://launcher.example.invalid",
                "launcher.example.invalid", ".launcher.example.invalid"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "https://launcher.example.invalid/api/v1/textures/skins/abc"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "https://cdn.launcher.example.invalid/skin.png"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "http://127.0.0.1:37130/gmlgetout/skin/skin-abc.png"));
        assertEquals(Boolean.TRUE, SkinDomainPolicy.check(
                "http://localhost:37130/gmlgetout/skin/skin-abc.png"));
    }

    @Test
    void keepsMojangRulesAndBlockedDomains() {
        assertNull(SkinDomainPolicy.check("https://textures.minecraft.net/texture/abc"));
        assertEquals(Boolean.FALSE, SkinDomainPolicy.check("https://bugs.mojang.com/x"));
        assertEquals(Boolean.FALSE, SkinDomainPolicy.check("https://education.minecraft.net/x"));
        assertNull(SkinDomainPolicy.check("ftp://launcher.example.invalid/x"));
        assertNull(SkinDomainPolicy.check("not a url"));
    }
}
