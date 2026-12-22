package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.ConstKey;
import compilerxyz.main.eval.TraceEntry;
import compilerxyz.main.eval.TraceFlow;
import compilerxyz.main.eval.Unique;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.MustCast;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import org.junit.jupiter.api.Test;

public final class T0280EditTraceTest {
    private static long id(SourceExpr e) {
        return e.id().value();
    }

    @Test
    public void test00000TraceRecordsBindsScopeUsesFieldDefinitionsAndFieldUses() {
        var e = new TestMbShorthand();
        var methodName = e.mb.str("used");
        var useKey = e.mb.str("used");
        var funcCall = e.call(e.fld(e.v("obj"), "func"), methodName);
        var holderSeq = e.seq(
                e.let("d", e.define()),
                e.let("obj", e.defObject(e.v("d"), "holder")),
                e.objectImpl(e.v("obj"), e.rec(e.p("out", e.strListType()))),
                e.callM(
                        funcCall,
                        "impl",
                        e.rec(
                                e.p("arg", e.mb.tupleOf()),
                                e.p("ret", e.retSome(e.mb.typesString())),
                                e.p("impl_body", e.stage(e.seq(e.ret(e.join(e.fld(e.v("inner"), "out"), ","))))),
                                e.p("exception_type", e.mb.optNoneType()))),
                e.let("mk", e.defFunc(e.v("d"), "mk")),
                e.funcImpl(
                        e.v("mk"),
                        e.mb.tupleOf(),
                        e.retSome(e.fld(e.v("obj"), "type")),
                        e.mb.optNoneType(),
                        e.stage(e.call(
                                e.lower(e.fld(e.v("obj"), "new")),
                                e.rec(e.p("out", e.listNew(e.mb.typesString(), e.s("start"))))))),
                e.finish(e.v("d")),
                e.ret(e.fld(e.v("mk"), "func")));
        var holder = e.lower(holderSeq);
        var mkBind = e.let("mk", holder);
        var hUse = e.v("mk");
        var hBind = e.let("h", e.call(hUse, e.tup()));
        var useField = e.mb.field(e.v("h"), useKey);
        var xBind = e.let("x", e.call(useField, e.tup()));
        var main = TList.of(mkBind, hBind, xBind, e.call(e.mb.log(), e.v("x")));
        var modules = new TMap<String, SourceModule>();
        modules.put("main", new SourceModule.V1(main));
        var gx = Helpers.newGx(modules);
        var res = Helpers.compile(gx, new SourceSpecAbsolute.Virtual("main"));
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result ->
                assertEquals("start", result.value().logs().get(0).message());
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        var trace = MustCast.mustCast(Helpers.TestCompiles.class, gx.compiles).compilesTracesMerged();
        var bindsAtX = new TList<String>();
        var scopeUsesOfMk = new TList<Long>();
        var defsOfUsed = new TList<Opt<Long>>();
        var defTypeIds = new TList<Opt<Unique>>();
        var defEntries = new TList<String>();
        var flowsAtHolder = new TList<TraceFlow>();
        var bindKeyLiterals = new TList<Boolean>();
        var bindTypeIds = new TList<Opt<Unique>>();
        var bindStateIds = new TList<Opt<Unique>>();
        var usesOfUsed = new TList<Opt<Long>>();
        for (var entry : trace) {
            switch (entry.variant()) {
                case TraceEntry.Variant.Bind variant -> {
                    if (entry.loc().expr().equals(Opt.some(id(xBind)))) bindsAtX.add(variant.display());
                    if (entry.loc().expr().equals(Opt.some(id(hBind)))) {
                        bindTypeIds.add(variant.typeId());
                        bindStateIds.add(variant.stateId());
                    }
                    if (entry.loc().expr().equals(Opt.some(id(xBind)))) {
                        bindKeyLiterals.add(variant.keyLiteral().optIsSome());
                    }
                }
                case TraceEntry.Variant.ScopeUse variant -> {
                    if (entry.loc().expr().equals(Opt.some(id(hUse))))
                        scopeUsesOfMk.add(variant.bind().expr().optUnwrap());
                }
                case TraceEntry.Variant.FieldDef variant -> {
                    if (variant.key().equals(new ConstKey.Str("used"))) {
                        defsOfUsed.add(variant.keyLiteral().optMap(l -> l.expr().optUnwrap()));
                        defTypeIds.add(Opt.some(variant.typeId()));
                        defEntries.add(entry.toString());
                    }
                }
                case TraceEntry.Variant.FieldUse variant -> {
                    if (entry.loc().expr().equals(Opt.some(id(useField)))) {
                        usesOfUsed.add(variant.keyLiteral().optMap(l -> l.expr().optUnwrap()));
                    }
                }
                case TraceEntry.Variant.Flow variant -> {
                    if (entry.loc().expr().equals(Opt.some(id(holderSeq)))) {
                        flowsAtHolder.add(variant.flow());
                    }
                }
            }
        }
        assertIterableEquals(TList.of("dynamic string"), bindsAtX, bindsAtX.toString());
        assertIterableEquals(TList.of(id(mkBind)), scopeUsesOfMk, scopeUsesOfMk.toString());
        assertIterableEquals(TList.of(Opt.some(id(methodName))), defsOfUsed, defEntries.toString());
        assertIterableEquals(defTypeIds, bindTypeIds, bindTypeIds.toString());
        assertEquals(1, bindStateIds.size(), bindStateIds.toString());
        var stateLoc = switch (bindStateIds.get(0).optUnwrap()) {
            case Unique.Source unique -> unique.creation().loc().expr();
            case Unique.Builtin unique -> throw new AssertionError(unique.toString());
        };
        assertEquals(Opt.some(id(funcCall)), stateLoc, bindStateIds.toString());
        assertTrue(!bindStateIds.get(0).equals(bindTypeIds.get(0)), bindStateIds.toString());
        assertIterableEquals(TList.of(Opt.some(id(useKey))), usesOfUsed, usesOfUsed.toString());
        assertIterableEquals(TList.of(true), bindKeyLiterals, bindKeyLiterals.toString());
        assertEquals(1, flowsAtHolder.size(), flowsAtHolder.toString());
        switch (flowsAtHolder.get(0)) {
            case TraceFlow.Seq flow -> assertEquals(8, flow.steps().size(), flow.toString());
            case TraceFlow.Branches flow -> throw new AssertionError(flow.toString());
            case TraceFlow.Loop flow -> throw new AssertionError(flow.toString());
            case TraceFlow.Labeled flow -> throw new AssertionError(flow.toString());
            case TraceFlow.Exit flow -> throw new AssertionError(flow.toString());
            case TraceFlow.Try flow -> throw new AssertionError(flow.toString());
            case TraceFlow.Throws flow -> throw new AssertionError(flow.toString());
        }
        assertTrue(trace.size() > 4);
    }
}
