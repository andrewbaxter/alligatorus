package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import compilerxyz.main.eval.DefinitionSetClassLoader;
import compilerxyz.main.eval.dynamic.CompositeClassEmitter;
import compilerxyz.main.eval.dynamic.JavaDataDescriptor;
import compilerxyz.main.eval.dynamic.JavaDataPack;
import compilerxyz.main.eval.dynamic.JvmConstants;
import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.main.langhelp.Compile;
import compilerxyz.main.syntax.SourceExpr;
import compilerxyz.main.syntax.SourceModule;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0038ConstContainerPackedTest {
    private static final int FLOAT_NAN_BITS = 0x7fc00123;

    private static final long DOUBLE_NAN_BITS = 0x7ff8000000000400L;

    private static final TList<String> EXPECTED = TList.of(
            "20",
            "70",
            "50",
            "const-lacks-5",
            "3",
            "2",
            "1",
            "2",
            "3",
            "4",
            "3",
            "true",
            "false",
            "true",
            "1",
            "-2",
            "300",
            Integer.toString(FLOAT_NAN_BITS),
            "1.5",
            Long.toString(DOUBLE_NAN_BITS),
            "-2.25",
            "3",
            "2",
            "1",
            "2",
            "0",
            "1",
            "-3");

    private static SourceExpr logStr(TestMbShorthand e, SourceExpr value) {
        return e.call(e.mb.log(), e.toStr(value));
    }

    private static SourceExpr lib(TestMbShorthand e) {
        var intBox = e.mb.typesIntBox();
        return e.lower(e.seq(
                e.let("mp", e.callM(e.mapType(intBox, intBox), "new", e.tup())),
                e.callM(e.v("mp"), "put", e.tup(e.n(1), e.n(10))),
                e.callM(e.v("mp"), "put", e.tup(e.n(2), e.n(20))),
                e.callM(e.v("mp"), "put", e.tup(e.n(-7), e.n(70))),
                e.ret(e.rec(
                        e.p("mp", e.v("mp")),
                        e.p("ints", e.listNew(e.mb.typesInt(), e.n(1), e.n(2), e.n(3))),
                        e.p("bools", e.listNew(e.mb.typesBool(), e.b(true), e.b(false), e.b(true))),
                        e.p("shorts", e.listNew(e.mb.builtin("types", "short"), e.n(1), e.n(-2), e.n(300))),
                        e.p(
                                "floats",
                                e.listNew(
                                        e.mb.builtin("types", "float"),
                                        e.call(
                                                e.evalBuiltin("float_from_bits"),
                                                e.mb.as(e.n(FLOAT_NAN_BITS), e.mb.typesInt())),
                                        e.n(1.5))),
                        e.p(
                                "doubles",
                                e.listNew(
                                        e.typesDouble(),
                                        e.call(
                                                e.evalBuiltin("double_from_bits"),
                                                e.mb.as(e.n((double) DOUBLE_NAN_BITS), e.mb.typesLong())),
                                        e.n(-2.25))),
                        e.p(
                                "nested",
                                e.listNew(
                                        e.listType(e.mb.typesByte()),
                                        e.listNew(e.mb.typesByte(), e.n(1), e.n(2)),
                                        e.listNew(e.mb.typesByte()),
                                        e.listNew(e.mb.typesByte(), e.n(-3))))))));
    }

    private static TList<SourceExpr> mainModule(TestMbShorthand e, SourceExpr importLib) {
        var intBox = e.mb.typesIntBox();
        var out = new TList<SourceExpr>();
        out.add(e.let("m", importLib));
        out.add(logStr(e, e.mb.as(e.callM(e.fld(e.v("m"), "mp"), "get", e.n(2)), e.mb.typesInt())));
        out.add(e.let("dm", e.mb.as(e.fld(e.v("m"), "mp"), e.mapType(intBox, intBox))));
        out.add(logStr(e, e.mb.as(e.callM(e.v("dm"), "get", e.n(-7)), e.mb.typesInt())));
        out.add(e.callM(e.v("dm"), "put", e.tup(e.n(5), e.n(50))));
        out.add(logStr(e, e.mb.as(e.callM(e.v("dm"), "get", e.n(5)), e.mb.typesInt())));
        out.add(e.ifElse(
                e.callM(e.fld(e.v("m"), "mp"), "has", e.n(5)),
                e.call(e.mb.log(), e.s("const-has-5")),
                e.call(e.mb.log(), e.s("const-lacks-5"))));
        out.add(logStr(e, e.fld(e.v("m"), "ints", "len")));
        out.add(logStr(e, e.callM(e.fld(e.v("m"), "ints"), "get", e.n(1))));
        out.add(e.foreach(e.fld(e.v("m"), "ints"), "i", logStr(e, e.v("i"))));
        out.add(e.let("copy", e.mb.as(e.fld(e.v("m"), "ints"), e.listType(e.mb.typesInt()))));
        out.add(e.push(e.v("copy"), e.n(4)));
        out.add(logStr(e, e.fld(e.v("copy"), "len")));
        out.add(logStr(e, e.fld(e.v("m"), "ints", "len")));
        out.add(e.foreach(
                e.fld(e.v("m"), "bools"),
                "b",
                e.ifElse(e.v("b"), e.call(e.mb.log(), e.s("true")), e.call(e.mb.log(), e.s("false")))));
        out.add(e.foreach(e.fld(e.v("m"), "shorts"), "s", logStr(e, e.v("s"))));
        out.add(logStr(e, e.call(e.evalBuiltin("float_to_bits"), e.callM(e.fld(e.v("m"), "floats"), "get", e.n(0)))));
        out.add(logStr(e, e.callM(e.fld(e.v("m"), "floats"), "get", e.n(1))));
        out.add(logStr(e, e.call(e.evalBuiltin("double_to_bits"), e.callM(e.fld(e.v("m"), "doubles"), "get", e.n(0)))));
        out.add(logStr(e, e.callM(e.fld(e.v("m"), "doubles"), "get", e.n(1))));
        out.add(logStr(e, e.fld(e.v("m"), "nested", "len")));
        out.add(e.foreach(
                e.fld(e.v("m"), "nested"),
                "row",
                e.seq(logStr(e, e.fld(e.v("row"), "len")), e.foreach(e.v("row"), "x", logStr(e, e.v("x"))))));
        return out;
    }

    private static TList<String> messages(Compile.CompileResult result) {
        var out = new TList<String>();
        for (var entry : result.logs()) out.add(entry.message());
        return out;
    }

    private static TList<String> compileVirtual(Helpers.GxAndArtifacts gxa) {
        var res = Helpers.compile(gxa.gx(), new SourceSpecAbsolute.Virtual("main"));
        Result.Ok<Compile.CompileResult, ?> ok;
        switch (res) {
            case Result.Ok<Compile.CompileResult, ?> result -> ok = result;
            case Result.Err<Compile.CompileResult, ?> result -> throw new AssertionError("compile failed: " + res);
        }
        return messages(ok.value());
    }

    @Test
    public void test00000PackedContainersRoundTripThroughCache(@TempDir Path tmp) throws IOException {
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        var le = new TestMbShorthand();
        Helpers.writeModule(src.resolve("lib.at"), TList.of(le.ret(lib(le))));

        var e = new TestMbShorthand();
        Helpers.writeModule(src.resolve("main.at"), mainModule(e, e.importLocal("lib", "lib.at")));
        var first = Helpers.compileOk(src.resolve("main.at"), tmp.resolve("cache"));
        assertIterableEquals(EXPECTED, messages(first), "packed constants must read back after export");

        var e2 = new TestMbShorthand();
        Helpers.writeModule(src.resolve("main2.at"), mainModule(e2, e2.importLocal("lib", "lib.at")));
        var second = Helpers.compileOk(src.resolve("main2.at"), tmp.resolve("cache"));
        assertIterableEquals(EXPECTED, messages(second), "the cached library must import its packed constants");
    }

    @Test
    public void test00010PrimitiveContainersExportPacked() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put("lib", new SourceModule.V1(TList.of(e.ret(lib(e)))));
        modules.put("main", new SourceModule.V1(mainModule(e, e.mb.importExpr(e.s("lib")))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        assertIterableEquals(EXPECTED, compileVirtual(gxa));
        assertEquals(
                1, Helpers.artifactsByTag(gxa.artifacts(), "map_const_packed").size());
        assertEquals(0, Helpers.artifactsByTag(gxa.artifacts(), "map_const").size());
        assertEquals(
                8, Helpers.artifactsByTag(gxa.artifacts(), "list_const_packed").size());
        assertEquals(1, Helpers.artifactsByTag(gxa.artifacts(), "list_const").size());
    }

    @Test
    public void test00020ReexportedConstantSharesOneDataArtifact() {
        var e = new TestMbShorthand();
        var modules = new TMap<String, SourceModule>();
        modules.put(
                "source",
                new SourceModule.V1(TList.of(e.ret(e.lower(
                        e.seq(e.ret(e.rec(e.p("ints", e.listNew(e.mb.typesInt(), e.n(4), e.n(5), e.n(6)))))))))));
        for (var name : new String[] {"left", "right"}) {
            modules.put(
                    name,
                    new SourceModule.V1(TList.of(
                            e.let("r", e.mb.importExpr(e.s("source"))),
                            e.ret(e.rec(e.p("ints", e.fld(e.v("r"), "ints")))))));
        }
        modules.put(
                "main",
                new SourceModule.V1(TList.of(
                        e.let("l", e.mb.importExpr(e.s("left"))),
                        e.let("r", e.mb.importExpr(e.s("right"))),
                        logStr(e, e.fld(e.v("l"), "ints", "len")),
                        logStr(e, e.callM(e.fld(e.v("r"), "ints"), "get", e.n(2))))));
        var gxa = Helpers.newGxWithArtifacts(modules);
        assertIterableEquals(TList.of("3", "6"), compileVirtual(gxa));
        assertEquals(
                1, Helpers.artifactsByTag(gxa.artifacts(), "list_const_packed").size());
    }

    @Test
    public void test00030PackedBodyNotElementMultipleIsCacheDamaged() {
        assertThrows(CacheDamaged.class, () -> JavaDataPack.unpackArray(JavaDataDescriptor.DESC_INT, new byte[5]));
        assertThrows(CacheDamaged.class, () -> JavaDataPack.unpackArray(JavaDataDescriptor.DESC_SHORT, new byte[3]));
        assertThrows(CacheDamaged.class, () -> JavaDataPack.unpack(JavaDataDescriptor.DESC_DOUBLE, new byte[12]));
    }

    @Test
    public void test00040CompositeStorageTagNameRoundTrip() throws ClassNotFoundException {
        var storages = TList.of(
                JvmConstants.DESC_OBJECT,
                JavaDataDescriptor.DESC_INT,
                JavaDataDescriptor.DESC_LONG,
                JavaDataDescriptor.DESC_BOOL,
                JavaDataDescriptor.DESC_DOUBLE,
                JavaDataDescriptor.DESC_FLOAT,
                JavaDataDescriptor.DESC_SHORT,
                JavaDataDescriptor.DESC_BYTE,
                JavaDataDescriptor.DESC_CHAR);
        for (var storage : storages) {
            var tagged = CompositeClassEmitter.binaryName(TList.of(storage));
            assertEquals(storage, JavaDataDescriptor.fromStorageTag(tagged.charAt(tagged.length() - 1)));
        }
        assertThrows(IllegalArgumentException.class, () -> JavaDataDescriptor.fromStorageTag('['));
        assertThrows(
                IllegalStateException.class,
                () -> CompositeClassEmitter.binaryName(TList.of(JvmConstants.DESC_STRING)));

        var slots = new TList<JavaDataDescriptor>();
        for (int i = 0; i < 3; i++) slots.add(JvmConstants.DESC_OBJECT);
        for (int i = 0; i < 22000; i++) slots.add(JavaDataDescriptor.DESC_INT);
        for (var storage : storages) slots.add(storage);
        slots.add(JavaDataDescriptor.DESC_LONG);
        long perSlotNameLength = 0;
        for (var slot : slots) perSlotNameLength += 2 + slot.value().length();
        assertTrue(perSlotNameLength > 65535, "the slot list must be wide enough to overflow a per-slot class name");

        var name = CompositeClassEmitter.binaryName(slots);
        assertTrue(name.length() < 256, () -> "run-length class name should stay short: " + name.length());
        var loader = new DefinitionSetClassLoader(
                Helpers.newGx(new TMap<>()), T0038ConstContainerPackedTest.class.getClassLoader(), new TList<>());
        var klass = loader.loadClass(name);
        var fieldTypes = new TMap<String, JavaDataDescriptor>();
        for (var field : klass.getDeclaredFields()) {
            fieldTypes.put(field.getName(), JavaDataDescriptor.fromClass(field.getType()));
        }
        assertEquals(slots.size(), fieldTypes.size());
        for (int i = 0; i < slots.size(); i++) {
            assertEquals(
                    slots.get(i),
                    fieldTypes.getOpt(CompositeClassEmitter.slotFieldName(i)).optUnwrap(),
                    "slot " + i);
        }
    }
}
