package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void hashesAndVerifiesUsingSpecifiedParameters() {
        char[] password = UUID.randomUUID().toString().toCharArray();
        String encoded = hasher.hash(password);
        String[] parts = encoded.split("\\$");
        assertEquals("PBKDF2WithHmacSHA256", parts[0]);
        assertEquals("600000", parts[1]);
        assertEquals(16, Base64.getDecoder().decode(parts[2]).length);
        assertEquals(32, Base64.getDecoder().decode(parts[3]).length);
        assertTrue(encoded.length() <= 255);
        assertTrue(hasher.verify(password, encoded));
        assertFalse(encoded.contains(new String(password)));
    }

    @Test
    void differentSaltForSamePassword() {
        char[] password = UUID.randomUUID().toString().toCharArray();
        String first = hasher.hash(password);
        String second = hasher.hash(password);
        assertFalse(first.equals(second), "Hash tidak boleh sama ketika salt berbeda.");
        assertFalse(first.split("\\$")[2].equals(second.split("\\$")[2]), "Salt harus unik.");
        assertTrue(hasher.verify(password, first));
        assertTrue(hasher.verify(password, second));
    }

    @Test
    void rejectsWrongPasswordAndTamperedHash() {
        char[] password = UUID.randomUUID().toString().toCharArray();
        String encoded = hasher.hash(password);
        assertFalse(hasher.verify(UUID.randomUUID().toString().toCharArray(), encoded));
        String[] parts = encoded.split("\\$");
        byte[] changed = Base64.getDecoder().decode(parts[3]);
        changed[0] ^= 1;
        parts[3] = Base64.getEncoder().encodeToString(changed);
        assertFalse(hasher.verify(password, String.join("$", parts)));
    }

    @Test
    void verifiesHashProducedIndependentlyByJdk() throws Exception {
        char[] password = UUID.randomUUID().toString().toCharArray();
        byte[] salt = new byte[16];
        java.util.Arrays.fill(salt, (byte) 7);
        PBEKeySpec specification = new PBEKeySpec(password, salt, 600000, 256);
        try {
            byte[] derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(specification).getEncoded();
            String encoded = "PBKDF2WithHmacSHA256$600000$" + Base64.getEncoder().encodeToString(salt)
                    + "$" + Base64.getEncoder().encodeToString(derived);
            assertTrue(hasher.verify(password, encoded));
        } finally {
            specification.clearPassword();
        }
    }

    @Test
    void rejectsMalformedAndUnsupportedHashesWithoutExpensiveParameters() {
        char[] password = UUID.randomUUID().toString().toCharArray();
        String salt = Base64.getEncoder().encodeToString(new byte[16]);
        String hash = Base64.getEncoder().encodeToString(new byte[32]);
        for (String encoded : new String[]{null, "", "not-a-hash", "x".repeat(256),
                "SHA256$600000$" + salt + "$" + hash,
                "PBKDF2WithHmacSHA256$2147483647$" + salt + "$" + hash,
                "PBKDF2WithHmacSHA256$0$" + salt + "$" + hash,
                "PBKDF2WithHmacSHA256$invalid$" + salt + "$" + hash,
                "PBKDF2WithHmacSHA256$600000$!!$!!",
                "PBKDF2WithHmacSHA256$600000$$",
                "PBKDF2WithHmacSHA256$600000$" + salt + "$AA==",
                "PBKDF2WithHmacSHA256$600000$" + salt + "$" + hash + "$extra"}) {
            assertFalse(hasher.verify(password, encoded));
        }
    }

    @Test
    void validatesBlankPasswords() {
        for (char[] password : new char[][]{null, new char[0], " \t\n".toCharArray()}) {
            assertThrows(ValidationException.class, () -> hasher.hash(password));
            assertFalse(hasher.verify(password, "invalid"));
        }
    }

    @Test
    void preservesCallerArrayAndPasswordWhitespace() {
        char[] password = (" " + UUID.randomUUID() + " ").toCharArray();
        char[] original = password.clone();
        String encoded = hasher.hash(password);
        assertTrue(hasher.verify(password, encoded));
        assertFalse(hasher.verify(new String(password).strip().toCharArray(), encoded));
        assertTrue(java.util.Arrays.equals(original, password), "Array pemanggil tidak boleh diubah.");
    }
}
