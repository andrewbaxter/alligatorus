package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;

import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0231ConstKeyTest {
    private static TList<String> logsOf(TMap<String, SourceModule> modules) {
        var res = Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, ?> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var out = new TList<String>();
        for (var log : ok.value().logs()) out.add(log.message());
        return out;
    }

    private static TList<String> logsOfMain(SourceExpr main) {
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(TList.of(main)));
        return logsOf(modules);
    }

    private static SourceExpr recordOfKeys(TestMbShorthand e, SourceExpr... keysAndValues) {
        var entries = new TList<SourceExpr.RecordEntry>(keysAndValues.length / 2);
        for (int i = 0; i < keysAndValues.length; i += 2) {
            entries.add(new SourceExpr.RecordEntry(keysAndValues[i], keysAndValues[i + 1]));
        }
        return e.mb.record(entries);
    }

    private static SourceExpr pairKey(TestMbShorthand e) {
        return e.tup(e.n(1), e.s("a"));
    }

    private static SourceExpr recordKey(TestMbShorthand e) {
        return recordOfKeys(e, e.s("a"), e.n(1), e.b(true), e.s("b"));
    }

    private static SourceExpr asKey(TestMbShorthand e, SourceExpr key) {
        return e.mb.as(key, e.mb.typesConstkey());
    }

    private static SourceExpr put(TestMbShorthand e, SourceExpr key, String value) {
        return e.callM(e.v("m"), "put", e.tup(asKey(e, key), e.dstr(value)));
    }

    private static SourceExpr logGet(TestMbShorthand e, SourceExpr map, SourceExpr key) {
        return e.call(e.mb.log(), e.callM(map, "get", asKey(e, key)));
    }

    private static SourceExpr freshUnique(TestMbShorthand e) {
        return e.call(e.mb.builtin("eval", "fresh_unique"), e.tup());
    }

    private static TList<SourceExpr> mapOfEveryKind(TestMbShorthand e) {
        return TList.of(
                e.let("u", freshUnique(e)),
                e.let("v", freshUnique(e)),
                e.let("m", e.mapNew(e.mb.typesConstkey(), e.mb.typesString())),
                put(e, e.v("u"), "uniq"),
                put(e, e.v("v"), "other uniq"),
                put(e, e.tup(e.v("u"), e.n(1)), "uniq pair"),
                put(e, pairKey(e), "pair"),
                put(e, recordKey(e), "record"),
                put(e, e.b(true), "bool"),
                put(e, e.n(3), "int"),
                put(e, e.s("3"), "string"));
    }

    private static SourceExpr seqAfter(TestMbShorthand e, TList<SourceExpr> first, SourceExpr... rest) {
        var all = new TList<SourceExpr>(first.size() + rest.length);
        all.addAll(first);
        for (var r : rest) all.add(r);
        return e.mb.seq(all);
    }

    @Test
    public void test00100MapKeysCompareByValue() {
        var e = new TestMbShorthand();
        var main = seqAfter(
                e,
                mapOfEveryKind(e),
                logGet(e, e.v("m"), pairKey(e)),
                logGet(e, e.v("m"), recordOfKeys(e, e.b(true), e.s("b"), e.s("a"), e.n(1))),
                logGet(e, e.v("m"), e.b(true)),
                logGet(e, e.v("m"), e.n(3)),
                logGet(e, e.v("m"), e.s("3")),
                logGet(e, e.v("m"), e.v("u")),
                logGet(e, e.v("m"), e.v("v")),
                logGet(e, e.v("m"), e.tup(e.v("u"), e.n(1))));
        assertIterableEquals(
                TList.of("pair", "record", "bool", "int", "string", "uniq", "other uniq", "uniq pair"),
                logsOfMain(main));
    }

    @Test
    public void test00200MapOfCompoundKeysExportRoundTrips() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "lib",
                new SourceModule.V1(TList.of(e.ret(e.lower(seqAfter(
                        e, mapOfEveryKind(e), e.ret(e.rec(e.p("m", e.v("m")), e.p("u", e.v("u"))))))))));
        modules.put(
                "main",
                new SourceModule.V1(TList.of(e.seq(
                        e.let("r", e.mb.importExpr(e.s("lib"))),
                        logGet(e, e.fld(e.v("r"), "m"), pairKey(e)),
                        logGet(e, e.fld(e.v("r"), "m"), recordKey(e)),
                        logGet(e, e.fld(e.v("r"), "m"), e.b(true)),
                        logGet(e, e.fld(e.v("r"), "m"), e.n(3)),
                        logGet(e, e.fld(e.v("r"), "m"), e.s("3")),
                        logGet(e, e.fld(e.v("r"), "m"), e.fld(e.v("r"), "u")),
                        logGet(e, e.fld(e.v("r"), "m"), e.tup(e.fld(e.v("r"), "u"), e.n(1)))))));
        assertIterableEquals(TList.of("pair", "record", "bool", "int", "string", "uniq", "uniq pair"), logsOf(modules));
    }

    @Test
    public void test00300BindingsNamedByEveryKind() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.mb.bindKey(e.n(3), e.dstr("int")),
                e.mb.bindKey(e.b(false), e.dstr("bool")),
                e.mb.bindKey(pairKey(e), e.dstr("pair")),
                e.mb.bindKey(recordKey(e), e.dstr("record")),
                e.call(e.mb.log(), e.mb.scopeUseKey(e.n(3))),
                e.call(e.mb.log(), e.mb.scopeUseKey(e.b(false))),
                e.call(e.mb.log(), e.mb.scopeUseKey(pairKey(e))),
                e.call(e.mb.log(), e.mb.scopeUseKey(recordKey(e))));
        assertIterableEquals(TList.of("int", "bool", "pair", "record"), logsOfMain(main));
    }

    @Test
    public void test00400FieldsKeyedByEveryKind() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let(
                        "r",
                        recordOfKeys(
                                e,
                                e.n(3),
                                e.dstr("int"),
                                e.b(true),
                                e.dstr("bool"),
                                pairKey(e),
                                e.dstr("pair"),
                                recordKey(e),
                                e.dstr("record"),
                                e.s("name"),
                                e.dstr("string"))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), e.n(3))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), e.b(true))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), pairKey(e))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), recordKey(e))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), e.s("name"))));
        assertIterableEquals(TList.of("int", "bool", "pair", "record", "string"), logsOfMain(main));
    }

    private static SourceExpr logIf(TestMbShorthand e, SourceExpr condition, String message) {
        return e.ifOnly(condition, e.call(e.mb.log(), e.dstr(message)));
    }

    @Test
    public void test00450KeysCompareWithEq() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let("u", freshUnique(e)),
                e.let("v", freshUnique(e)),
                logIf(e, e.mb.operatorEq(asKey(e, pairKey(e)), asKey(e, e.tup(e.n(1), e.s("a")))), "pair eq"),
                logIf(e, e.mb.operatorNe(asKey(e, e.n(1)), asKey(e, e.s("1"))), "int ne string"),
                logIf(e, e.mb.operatorEq(asKey(e, recordKey(e)), asKey(e, recordKey(e))), "record eq"),
                logIf(e, e.mb.operatorEq(asKey(e, e.v("u")), asKey(e, e.v("u"))), "uniq eq"),
                logIf(e, e.mb.operatorNe(asKey(e, e.v("u")), asKey(e, e.v("v"))), "uniq ne"),
                logIf(
                        e,
                        e.mb.operatorEq(asKey(e, e.tup(e.v("u"), e.n(1))), asKey(e, e.tup(e.v("u"), e.n(1)))),
                        "uniq pair eq"),
                logIf(
                        e,
                        e.mb.operatorNe(asKey(e, e.tup(e.v("u"), e.n(1))), asKey(e, e.tup(e.v("u"), e.n(2)))),
                        "uniq pair ne"));
        assertIterableEquals(
                TList.of("pair eq", "int ne string", "record eq", "uniq eq", "uniq ne", "uniq pair eq", "uniq pair ne"),
                logsOfMain(main));
    }

    @Test
    public void test00700MethodsKeyedByEveryKind() {
        var e = new TestMbShorthand();
        var implRecord = e.mb.record(TList.of(
                new SourceExpr.RecordEntry(e.n(3), e.mb.stage(e.mb.operatorMul(e.v("inner"), e.intOf(2)))),
                new SourceExpr.RecordEntry(recordKey(e), e.mb.stage(e.mb.operatorAdd(e.v("inner"), e.v("arg"))))));
        var lib = e.lower(e.seq(
                e.let("d", e.define()),
                e.let("iface", e.callM0(e.v("d"), "interface")),
                e.interfaceImpl(e.v("iface")),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", e.n(3)),
                                e.p("arg", e.tup()),
                                e.p("ret", e.retSome(e.mb.typesInt())),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.callM(
                        e.v("iface"),
                        "func",
                        e.rec(
                                e.p("name", recordKey(e)),
                                e.p("arg", e.mb.typesInt()),
                                e.p("ret", e.retSome(e.mb.typesInt())),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.let("counter", e.defObject(e.v("d"), "counter")),
                e.objectImpl(e.v("counter"), e.mb.typesInt()),
                e.callM(
                        e.callM(e.v("counter"), "func", e.b(true)),
                        "impl",
                        e.rec(
                                e.p("arg", e.mb.typesInt()),
                                e.p("ret", e.retSome(e.mb.typesInt())),
                                e.p("impl_body", e.mb.stage(e.mb.operatorSub(e.v("inner"), e.v("arg")))),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.callM(
                        e.v("counter"),
                        "impl_interface",
                        e.rec(
                                e.p("iface_ref", e.fld(e.v("iface"), "type")),
                                e.p(
                                        "record",
                                        e.call(
                                                e.mb.field(
                                                        e.mb.call(
                                                                e.mb.typesMap(),
                                                                e.mb.tupleOf(e.mb.typesConstkey(), e.mb.typesExpr())),
                                                        e.s("new")),
                                                implRecord)))),
                e.finish(e.v("d")),
                e.ret(e.rec(e.p("make", e.fld(e.v("counter"), "new")), e.p("iface_t", e.fld(e.v("iface"), "type"))))));
        var main = e.seq(
                e.let("lib", lib),
                e.let("c", e.call(e.fld(e.v("lib"), "make"), e.intOf(7))),
                e.call(e.mb.log(), e.toStr(e.call(e.mb.field(e.fld(e.v("lib"), "iface_t"), e.n(3)), e.tup(e.v("c"))))),
                e.call(
                        e.mb.log(),
                        e.toStr(e.call(
                                e.mb.field(e.fld(e.v("lib"), "iface_t"), recordKey(e)), e.tup(e.v("c"), e.intOf(5))))),
                e.call(e.mb.log(), e.toStr(e.call(e.mb.field(e.v("c"), e.b(true)), e.intOf(4)))));
        assertIterableEquals(TList.of("14", "12", "3"), logsOfMain(main));
    }

    @Test
    public void test00500TupleIsTheRecordOfItsIndices() {
        var e = new TestMbShorthand();
        var main = e.seq(
                e.let(
                        "tt",
                        e.lower(e.seq(
                                e.let("l", e.listNew(e.mb.evalType(), e.mb.typesString())),
                                e.callM(e.v("l"), "push", e.mb.typesString()),
                                e.ret(e.call(e.mb.builtin("types", "tuple"), e.v("l")))))),
                e.let("r", e.mb.as(recordOfKeys(e, e.n(1), e.dstr("b"), e.n(0), e.dstr("a")), e.v("tt"))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), e.n(0))),
                e.call(e.mb.log(), e.mb.field(e.v("r"), e.n(1))),
                e.let("t", e.tup(e.dstr("c"), e.dstr("d"))),
                e.call(e.mb.log(), e.mb.field(e.v("t"), e.n(1))));
        assertIterableEquals(TList.of("a", "b", "d"), logsOfMain(main));
    }

    private static void assertNotAKey(SourceExpr key) {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "main",
                new SourceModule.V1(TList.of(e.seq(
                        e.let("r", recordOfKeys(e, e.s("name"), e.dstr("string"))),
                        e.call(e.mb.log(), e.mb.field(e.v("r"), key))))));
        switch (Helpers.compile(Helpers.newGx(modules), new SourceSpecAbsolute.Virtual("main"))) {
            case Result.Ok<Compile.CompileResult, ?> result -> throw new AssertionError("expected a compile error");
            case Result.Err<Compile.CompileResult, ?> result -> {}
        }
    }

    @Test
    public void test00800NonConstantsAreNotKeys() {
        var e = new TestMbShorthand();
        assertNotAKey(e.tup(e.n(1), e.dstr("a")));
        assertNotAKey(e.mb.num(1.5));
        assertNotAKey(e.tup(e.n(1), e.mb.num(1.5)));
    }
}
