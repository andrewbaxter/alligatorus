package compilerxyz.main.eval.dynamic;

import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.IList;

public record JavaClassCompanion(String binaryName, byte[] bytecode, IList<QExprId> locs) {}
