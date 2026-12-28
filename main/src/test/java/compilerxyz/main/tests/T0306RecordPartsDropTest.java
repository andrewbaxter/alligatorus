package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.prelude.util.TList;
import org.junit.jupiter.api.Test;

public final class T0306RecordPartsDropTest {
    private static SourceExpr parts(TestMb mb) {
        return mb.recordOf(TList.of(
                new TestMb.RecordPair("a", mb.as(mb.num(2.0), mb.scopeUse("even_type"))),
                new TestMb.RecordPair("b", mb.as(mb.num(3.0), mb.scopeUse("even_type")))));
    }

    @Test
    public void test00000TemporaryFieldAccessDropsTheOtherPartOnce() {
        var mb = new TestMb();
        var messages = T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                mb.bind("kept", mb.field(parts(mb), mb.str("a"))),
                mb.call(mb.log(), mb.str("accessed"))));
        assertIterableEquals(TList.of("drop_odd", "accessed", "drop_even"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00010BoundRecordDropsEachPartOnceInReverseOrder() {
        var mb = new TestMb();
        var messages = T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                mb.bind("whole", parts(mb)),
                mb.call(mb.log(), mb.str("bound"))));
        assertIterableEquals(TList.of("bound", "drop_odd", "drop_even"), messages, () -> "got logs=" + messages);
    }

    @Test
    public void test00020DiscardedRecordDropsEachPartOnce() {
        var mb = new TestMb();
        var messages = T0165MutableDropForkTest.compileAndRun(T0165MutableDropForkTest.moduleSeq(
                T0165MutableDropForkTest.bindEvenOddType(mb, "MutCanary"),
                parts(mb),
                mb.call(mb.log(), mb.str("discarded"))));
        assertIterableEquals(TList.of("drop_odd", "drop_even", "discarded"), messages, () -> "got logs=" + messages);
    }
}
