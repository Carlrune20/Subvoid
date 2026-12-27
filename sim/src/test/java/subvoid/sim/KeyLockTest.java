package subvoid.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KeyLockTest {
    @Test
    void theCodeIsALineInTheScript() {
        assertEquals("4821", KeyLock.code("# Armory\ncode 4821\n"));
        assertEquals("00012345", KeyLock.code("  code\t00012345"));
        for (String none : new String[] {"", "code", "code 123", "code 123456789", "code 12a4", "echo code 4821", "# code 4821"}) assertEquals("", KeyLock.code(none), none);
    }

    @Test
    void aNewCodeLeavesTheRestOfTheScript() {
        assertEquals("# Armory\ncode 77777\necho hi\n", KeyLock.with("# Armory\ncode 4821\necho hi\n", "77777"));
        assertEquals("code 1234\n", KeyLock.with("", "1234"));
        assertEquals("echo hi\ncode 1234\n", KeyLock.with("echo hi", "1234"));
    }

    @Test
    void aWrongCodeMakesPeopleWait() {
        KeyLock lock = new KeyLock();
        assertEquals(KeyLock.Answer.WRONG, lock.enter("1111", "4821"));
        assertEquals(KeyLock.Answer.BUSY, lock.enter("4821", "4821"));
        for (int i = 0; i < KeyLock.WAIT; i++) lock.tick();
        assertFalse(lock.busy());
        assertEquals(KeyLock.Answer.RIGHT, lock.enter("4821", "4821"));
        assertEquals(KeyLock.Answer.WRONG, lock.enter("", ""));
        assertTrue(lock.busy());
    }
}
