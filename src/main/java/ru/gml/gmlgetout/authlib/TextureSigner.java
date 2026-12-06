package ru.gml.gmlgetout.authlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.SecureFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Local RSA key for signing Yggdrasil textures properties. The public key is exposed in the bridge metadata; the
 * private key stays in the game config directory with owner-only permissions.
 */
public final class TextureSigner {
    private static final String PRIVATE_FILE = "skin-signing-key.pk8";
    private static final String PUBLIC_FILE = "skin-signing-key.pub";
    private final Path directory;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public TextureSigner(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
        try {
            SecureFiles.createPrivateDirectory(this.directory);
            PrivateKey loadedPrivate = null;
            PublicKey loadedPublic = null;
            Path privatePath = this.directory.resolve(PRIVATE_FILE);
            Path publicPath = this.directory.resolve(PUBLIC_FILE);
            if (Files.isRegularFile(privatePath)) {
                loadedPrivate = KeyFactory.getInstance("RSA")
                        .generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(privatePath)));
            }
            if (Files.isRegularFile(publicPath)) {
                loadedPublic = KeyFactory.getInstance("RSA")
                        .generatePublic(new X509EncodedKeySpec(Files.readAllBytes(publicPath)));
            }
            if (loadedPrivate == null) {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                KeyPair pair = generator.generateKeyPair();
                loadedPrivate = pair.getPrivate();
                loadedPublic = pair.getPublic();
                IO.atomicWrite(privatePath, loadedPrivate.getEncoded());
                IO.atomicWrite(publicPath, loadedPublic.getEncoded());
                SecureFiles.restrictToOwner(privatePath);
                SecureFiles.restrictToOwner(publicPath);
            } else if (loadedPublic == null && loadedPrivate instanceof RSAPrivateCrtKey crtKey) {
                loadedPublic = KeyFactory.getInstance("RSA")
                        .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
                IO.atomicWrite(publicPath, loadedPublic.getEncoded());
                SecureFiles.restrictToOwner(publicPath);
            }
            if (loadedPublic == null) {
                throw new IllegalStateException("Unable to load or derive the skin signing public key");
            }
            this.privateKey = loadedPrivate;
            this.publicKey = loadedPublic;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to initialize the skin signing key", e);
        }
    }

    public String publicPem() {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(publicKey.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + base64 + "\n-----END PUBLIC KEY-----";
    }

    public String publicBase64() {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    public PublicKey publicKey() {
        return publicKey;
    }

    public String sign(String value) {
        try {
            Signature signature = Signature.getInstance("SHA1withRSA");
            signature.initSign(privateKey);
            signature.update(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign textures property", e);
        }
    }

    public JsonObject texturesProperty(String profileIdNoDashes, String profileName, String skinUrl,
                                       String capeUrl, boolean slim) {
        JsonObject root = new JsonObject();
        root.addProperty("timestamp", System.currentTimeMillis());
        root.addProperty("profileId", profileIdNoDashes);
        root.addProperty("profileName", profileName);
        JsonObject textures = new JsonObject();
        if (skinUrl != null && !skinUrl.isBlank()) {
            JsonObject skin = new JsonObject();
            skin.addProperty("url", skinUrl);
            if (slim) {
                JsonObject metadata = new JsonObject();
                metadata.addProperty("model", "slim");
                skin.add("metadata", metadata);
            }
            textures.add("SKIN", skin);
        }
        if (capeUrl != null && !capeUrl.isBlank()) {
            JsonObject cape = new JsonObject();
            cape.addProperty("url", capeUrl);
            textures.add("CAPE", cape);
        }
        root.add("textures", textures);
        String value = Base64.getEncoder().encodeToString(Json.COMPACT.toJson(root).getBytes(StandardCharsets.UTF_8));
        JsonObject property = new JsonObject();
        property.addProperty("name", "textures");
        property.addProperty("value", value);
        property.addProperty("signature", sign(value));
        return property;
    }

    public JsonObject texturesPropertyFromValue(String value, String profileIdNoDashes, String profileName,
                                                String skinUrl, String capeUrl, boolean slim) {
        return texturesProperty(profileIdNoDashes, profileName, skinUrl, capeUrl, slim);
    }

    public Path directory() {
        return directory;
    }

    public static JsonObject addProperty(JsonObject profile, JsonObject property) {
        JsonArray properties = profile.has("properties") && profile.get("properties").isJsonArray()
                ? profile.getAsJsonArray("properties") : new JsonArray();
        for (int i = 0; i < properties.size(); i++) {
            if (properties.get(i).isJsonObject() && "textures".equals(
                    properties.get(i).getAsJsonObject().has("name")
                            ? properties.get(i).getAsJsonObject().get("name").getAsString() : "")) {
                properties.set(i, property);
                profile.add("properties", properties);
                return profile;
            }
        }
        properties.add(property);
        profile.add("properties", properties);
        return profile;
    }

    public static String decodeTexturesValue(String value) {
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
