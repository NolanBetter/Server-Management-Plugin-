package dev.nolanbetter.servermanagement.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WebAccountsTest {
    @TempDir
    Path folder;

    private WebAccounts open() {
        return new WebAccounts(folder.resolve("browser-players.yml").toFile());
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void onlyTheRightPasswordWorksAlsoAfterARestart() throws IOException {
        assertTrue(open().create("Web-Nolan", bytes("kiwi42é")));
        WebAccounts accounts = open();
        assertTrue(accounts.check("Web-Nolan", bytes("kiwi42é")));
        assertTrue(accounts.check("web-NOLAN", bytes("kiwi42é")));
        assertFalse(accounts.check("Web-Nolan", bytes("Kiwi42é")));
        assertFalse(accounts.check("Web-Nolan", bytes("")));
        assertFalse(accounts.check("Web-Somebody", bytes("kiwi42é")));
    }

    @Test
    void aNameCanOnlyBeTakenOnce() throws IOException {
        WebAccounts accounts = open();
        assertTrue(accounts.create("Web-Nolan", bytes("first")));
        assertFalse(accounts.create("Web-nolan", bytes("second")));
        assertTrue(accounts.check("Web-Nolan", bytes("first")));
        assertEquals("Web-Nolan", accounts.find("WEB-NOLAN"));
    }

    @Test
    void thePasswordIsNotInTheFile() throws IOException {
        open().create("Web-Nolan", bytes("bananabread"));
        assertFalse(Files.readString(folder.resolve("browser-players.yml")).contains("bananabread"));
    }

    @Test
    void aRememberedBrowserOnlyOpensItsOwnName() throws IOException {
        WebAccounts accounts = open();
        accounts.create("Web-Nolan", bytes("first"));
        accounts.create("Web-Other", bytes("second"));
        byte[] token = accounts.remember("Web-Nolan");
        assertTrue(open().remembers("Web-Nolan", token));
        assertFalse(open().remembers("Web-Other", token));
        assertFalse(open().remembers("Web-Nolan", null));
        assertFalse(open().remembers("Web-Nolan", new byte[32]));
    }

    @Test
    void aNewPasswordShutsOutTheOldOneAndItsBrowsers() throws IOException {
        WebAccounts accounts = open();
        accounts.create("Web-Nolan", bytes("first"));
        byte[] token = accounts.remember("Web-Nolan");
        String password = accounts.newPassword("Web-Nolan");
        assertTrue(accounts.check("Web-Nolan", bytes(password)));
        assertFalse(accounts.check("Web-Nolan", bytes("first")));
        assertFalse(accounts.remembers("Web-Nolan", token));
        assertNull(accounts.newPassword("Web-Nobody"));
    }

    @Test
    void longNamesAreCutButKeepTheirStart() {
        assertEquals("Web-Nolan", WebNames.full("Web-", "Nolan"));
        assertEquals("Web-ABCDEFGHIJKL", WebNames.full("Web-", "ABCDEFGHIJKLMNOP"));
        assertEquals(WebNames.id("Web-Nolan"), WebNames.id("WEB-nolan"));
        assertNotEquals(WebNames.id("Web-Nolan"), WebNames.id("Web-Nolan2"));
    }
}
