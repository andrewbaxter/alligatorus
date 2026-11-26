package compilerxyz.main.tests;

import static compilerxyz.main.tests.T0130DropThrowTest.compileOk;
import static compilerxyz.main.tests.T0130DropThrowTest.messages;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ExprErr;
import compilerxyz.main.eval.dynamic.JavaClassCompiled;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import org.junit.jupiter.api.Test;

public final class T0241ClassSplitTest {
    private static final long BIG = 1_000_000_000_000L;

    private static TMap<String, SourceModule> mainOf(TList<SourceExpr> body) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(body));
        return modules;
    }

    private static TList<String> run(TList<SourceExpr> body) {
        return messages(compileOk(mainOf(body)));
    }

    private static SourceExpr dynLong(TestMb mb, long value) {
        return mb.as(mb.num(value), mb.typesLong());
    }

    private static SourceExpr log(TestMb mb, SourceExpr text) {
        return mb.call(mb.log(), text);
    }

    private static TList<SourceExpr> probe(TestMbShorthand e, String list, int last) {
        var mb = e.mb;
        return TList.of(
                log(mb, e.toStr(mb.field(e.v(list), mb.str("len")))),
                log(mb, e.toStr(e.callM(e.v(list), "get", mb.num(0)))),
                log(mb, e.toStr(e.callM(e.v(list), "get", mb.num(last)))));
    }

    private static SourceExpr distinctDynamicLongs(TestMbShorthand e, int n, SourceExpr offset) {
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = e.mb.operatorAdd(dynLong(e.mb, BIG + i), offset);
        return e.listNew(e.mb.typesLong(), elements);
    }

    private static boolean hasCompanion(TOrderedMap<String, JavaClassCompiled> compiled) {
        for (var klass : compiled.values()) {
            if (!klass.companions().isEmpty()) return true;
        }
        return false;
    }

    @Test
    public void test00000DistinctLongConstants() {
        var e = new TestMbShorthand();
        int n = 40000;
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = dynLong(e.mb, BIG + i);
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("l", e.listNew(e.mb.typesLong(), elements)));
        body.addAll(probe(e, "l", n - 1));
        body.add(e.callM(e.v("l"), "set", e.mb.tupleOf(e.mb.num(0), dynLong(e.mb, 5))));
        body.add(e.mb.bind("m", e.listNew(e.mb.typesLong(), elements)));
        body.add(log(e.mb, e.toStr(e.callM(e.v("l"), "get", e.mb.num(0)))));
        body.add(log(e.mb, e.toStr(e.callM(e.v("m"), "get", e.mb.num(0)))));
        assertIterableEquals(TList.of("40000", "1000000000000", "1000000039999", "5", "1000000000000"), run(body));
    }

    @Test
    public void test00100StringConstants() {
        var e = new TestMbShorthand();
        int n = 70000;
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = e.dstr(i % 3 == 0 ? "é" + i : i % 3 == 1 ? "" : "s" + i);
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("l", e.listNew(e.mb.typesString(), elements)));
        body.add(log(e.mb, e.toStr(e.mb.field(e.v("l"), e.mb.str("len")))));
        body.add(log(e.mb, e.callM(e.v("l"), "get", e.mb.num(0))));
        body.add(log(e.mb, e.callM(e.v("l"), "get", e.mb.num(1))));
        body.add(log(e.mb, e.callM(e.v("l"), "get", e.mb.num(n - 1))));
        assertIterableEquals(TList.of("70000", "é0", "", "é69999"), run(body));
    }

    @Test
    public void test00200RepeatedLongConstants() {
        var e = new TestMbShorthand();
        int n = 120000;
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = dynLong(e.mb, 7);
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("l", e.listNew(e.mb.typesLong(), elements)));
        body.addAll(probe(e, "l", n - 1));
        assertIterableEquals(TList.of("120000", "7", "7"), run(body));
    }

    @Test
    public void test00300DistinctDynamicLongsUseCompanionClasses() {
        var e = new TestMbShorthand();
        int n = 40000;
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("x", dynLong(e.mb, 1)));
        body.add(e.mb.bind("l", distinctDynamicLongs(e, n, e.v("x"))));
        body.addAll(probe(e, "l", n - 1));
        var result = Helpers.compileCaptured(mainOf(body));
        assertTrue(hasCompanion(result.compiled()));
        assertIterableEquals(TList.of("40000", "1000000000001", "1000000040000"), messages(result));
    }

    @Test
    public void test00400LocatedStringsUseCompanionClasses() {
        var e = new TestMbShorthand();
        int n = 70000;
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = e.toStr(dynLong(e.mb, i));
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("l", e.listNew(e.mb.typesString(), elements)));
        body.add(log(e.mb, e.callM(e.v("l"), "get", e.mb.num(n - 1))));
        var result = Helpers.compileCaptured(mainOf(body));
        assertTrue(hasCompanion(result.compiled()));
        assertIterableEquals(TList.of("69999"), messages(result));
    }

    @Test
    public void test00500ThrowInCompanionChunkIsLocated() {
        var e = new TestMbShorthand();
        var mb = e.mb;
        var div = mb.operatorDiv(mb.as(mb.num(1.0), mb.typesInt()), mb.scopeUse("z"));
        var body = new TList<SourceExpr>();
        body.add(mb.bind("z", mb.as(mb.num(0.0), mb.typesInt())));
        body.add(mb.bind("x", dynLong(mb, 1)));
        body.add(mb.bind("l", distinctDynamicLongs(e, 40000, e.v("x"))));
        body.add(log(mb, e.toStr(div)));
        var gx = Helpers.newGx(mainOf(body));
        gx.captureBytecode = true;
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        var errs =
                switch (res) {
                    case Result.Ok<Compile.CompileResult, TList<ExprErr>> result ->
                        throw new AssertionError("expected evaluation to fail; got: " + res);
                    case Result.Err<Compile.CompileResult, TList<ExprErr>> result -> result.error();
                };
        assertTrue(hasCompanion(gx.capturedCompiled));
        assertEquals(1, errs.size());
        assertEquals(div.id().value(), errs.get(0).loc().expr().optUnwrap());
    }

    @Test
    public void test00600CompanionOutputIsDeterministic() {
        var e = new TestMbShorthand();
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("x", dynLong(e.mb, 1)));
        body.add(e.mb.bind("l", distinctDynamicLongs(e, 40000, e.v("x"))));
        body.addAll(probe(e, "l", 39999));
        var first = Helpers.compileCaptured(mainOf(body)).bytecode();
        var second = Helpers.compileCaptured(mainOf(body)).bytecode();
        assertIterableEquals(TList.from(first.keySet()), TList.from(second.keySet()));
        for (var name : first.keySet()) {
            assertArrayEquals(
                    first.getOpt(name).optUnwrap(), second.getOpt(name).optUnwrap(), name);
        }
    }

    @Test
    public void test00700DefinedFunctionBodyUsesCompanionClasses() {
        var e = new TestMbShorthand();
        int n = 40000;
        var fnBody = e.seq(
                e.let("l", distinctDynamicLongs(e, n, e.v("arg"))),
                e.ret(e.toStr(e.callM(e.v("l"), "get", e.mb.num(n - 1)))));
        var func = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("f", e.defFunc(e.v("d"), "f")),
                e.funcImpl(
                        e.v("f"), e.mb.typesLong(), e.retSome(e.mb.typesString()), e.mb.optNoneType(), e.stage(fnBody)),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("f"), "func"))));
        var body = TList.of(
                e.let("f", func),
                log(e.mb, e.call(e.v("f"), dynLong(e.mb, 2))),
                log(e.mb, e.call(e.v("f"), dynLong(e.mb, 3))));
        var result = Helpers.compileCaptured(mainOf(body));
        assertTrue(hasCompanion(result.compiled()));
        assertIterableEquals(TList.of("1000000040001", "1000000040002"), messages(result));
    }

    @Test
    public void test00750ObjectMethodBodyUsesCompanionClasses() {
        var e = new TestMbShorthand();
        int n = 40000;
        var methodBody = e.seq(
                e.let("l", distinctDynamicLongs(e, n, e.mb.operatorAdd(e.v("arg"), e.v("inner")))),
                e.ret(e.toStr(e.callM(e.v("l"), "get", e.mb.num(n - 1)))));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("o", e.defObject(e.v("d"), "o")),
                e.objectImpl(e.v("o"), e.mb.typesLong()),
                e.methodImpl(
                        e.v("o"),
                        "get",
                        e.mb.typesLong(),
                        e.retSome(e.mb.typesString()),
                        e.mb.optNoneType(),
                        e.stage(methodBody)),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("o"), "new"))));
        var body = TList.of(
                e.let("make", lib),
                e.let("h", e.call(e.v("make"), dynLong(e.mb, 1))),
                log(e.mb, e.callM(e.v("h"), "get", dynLong(e.mb, 2))));
        var result = Helpers.compileCaptured(mainOf(body));
        assertTrue(hasCompanion(result.compiled()));
        assertIterableEquals(TList.of("1000000040002"), messages(result));
    }

    @Test
    public void test00800LiftedByteList() {
        var e = new TestMbShorthand();
        int n = 70000;
        var elements = new SourceExpr[n];
        for (int i = 0; i < n; i++) elements[i] = e.mb.num(i % 100);
        var body = new TList<SourceExpr>();
        body.add(e.mb.bind("l", e.lower(e.listNew(e.mb.typesByte(), elements))));
        body.addAll(probe(e, "l", n - 1));
        assertIterableEquals(TList.of("70000", "0", "99"), run(body));
    }
}
