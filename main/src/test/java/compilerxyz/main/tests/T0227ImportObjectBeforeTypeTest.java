package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.prelude.util.TList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public final class T0227ImportObjectBeforeTypeTest {

    @Test
    public void test00000MethodResultIntoFunctionThroughImport(@TempDir Path tmp) throws IOException {
        var e = new TestMbShorthand();
        var src = tmp.resolve("src");
        Files.createDirectories(src);
        Helpers.writeModule(
                src.resolve("lib.at"),
                TList.of(e.ret(e.lower(e.seq(
                        e.let("d", e.define()),
                        e.let("box", e.defObject(e.v("d"), "box")),
                        e.objectImpl(e.v("box"), e.mb.typesString()),
                        e.methodImpl(
                                e.v("box"),
                                "text",
                                e.mb.tupleOf(),
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.v("inner"))),
                        e.let("holder", e.callM0(e.v("d"), "interface")),
                        e.interfaceImpl(e.v("holder")),
                        e.callM(
                                e.v("holder"),
                                "func",
                                e.rec(
                                        e.p("name", e.s("get")),
                                        e.p("arg", e.mb.tupleOf()),
                                        e.p("ret", e.retSome(e.fld(e.v("box"), "type"))),
                                        e.p("exception_type", e.mb.optNoneType()))),
                        e.let("cell", e.defObject(e.v("d"), "cell")),
                        e.objectImpl(e.v("cell"), e.fld(e.v("box"), "type")),
                        e.implInterface(e.v("cell"), e.fld(e.v("holder"), "type"), e.p("get", e.v("inner"))),
                        e.let("make", e.defFunc(e.v("d"), "make_cell")),
                        e.funcImpl(
                                e.v("make"),
                                e.mb.typesString(),
                                e.retSome(e.fld(e.v("cell"), "type")),
                                e.mb.optNoneType(),
                                e.stage(e.call(
                                        e.lower(e.fld(e.v("cell"), "new")),
                                        e.call(e.lower(e.fld(e.v("box"), "new")), e.v("arg"))))),
                        e.let("label", e.defFunc(e.v("d"), "label")),
                        e.funcImpl(
                                e.v("label"),
                                e.fld(e.v("box"), "type"),
                                e.retSome(e.mb.typesString()),
                                e.mb.optNoneType(),
                                e.stage(e.callM0(e.v("arg"), "text"))),
                        e.finish(e.v("d")),
                        e.ret(e.rec(
                                e.p("label", e.fld(e.v("label"), "func")),
                                e.p("holder_t", e.fld(e.v("holder"), "type")),
                                e.p("make_cell", e.fld(e.v("make"), "func")),
                                e.p("box_t", e.fld(e.v("box"), "type")))))))));
        Helpers.writeModule(
                src.resolve("main.at"),
                TList.of(
                        e.let("lib", e.importLocal("lib", "lib.at")),
                        e.let("c", e.call(e.fld(e.v("lib"), "make_cell"), e.s("hi"))),
                        e.call(
                                e.mb.log(),
                                e.call(
                                        e.fld(e.v("lib"), "label"),
                                        e.call(e.fld(e.v("lib"), "holder_t", "get"), e.tup(e.v("c")))))));
        var ok = Helpers.compileOk(src.resolve("main.at"), tmp.resolve("cache"));
        assertEquals("hi", ok.logs().get(0).message());
    }
}
