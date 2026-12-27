package turing;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static turing.Engine.*;

class CheckpointTest {
    @Test void resumesIndependentBranches() {
        var def = ProgramParser.parse(List.of("q0 1 q0 0 R", "q0 _ accept _ S"));
        var original = new Machine(def, "11");
        original.step(0);
        var saved = original.checkpoint();
        assertEquals(Status.ACCEPTED, original.run(10));
        var resumed = Machine.resume(saved, 10);
        assertEquals("01", resumed.tape(0).contents());
        assertEquals(1, resumed.steps());
        assertEquals(0, resumed.undoDepth());
        assertEquals(Status.ACCEPTED, resumed.run(10));
        assertEquals(original.checkpoint(), resumed.checkpoint());
        assertTrue(resumed.undo());
        assertEquals(Status.ACCEPTED, original.status());
    }

    @Test void preservesUndefinedAndRejectsInvalidSnapshots() {
        var def = ProgramParser.parse(List.of("q0 1 accept 1 S"));
        var machine = new Machine(def, "");
        assertEquals(Status.UNDEFINED, machine.step(0));
        var saved = machine.checkpoint();
        assertEquals(Status.UNDEFINED, Machine.resume(saved, 0).status());
        assertThrows(IllegalArgumentException.class, () ->
                new Checkpoint(def, "q0", 0, Status.ACCEPTED, saved.tapes()));
        assertThrows(UnsupportedOperationException.class, () ->
                saved.tapes().getFirst().cells().put(0L, '1'));
    }
}
