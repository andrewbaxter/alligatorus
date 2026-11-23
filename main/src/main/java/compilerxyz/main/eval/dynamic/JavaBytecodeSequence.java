package compilerxyz.main.eval.dynamic;

import static org.objectweb.asm.Opcodes.ASTORE;
import static org.objectweb.asm.Opcodes.ATHROW;
import static org.objectweb.asm.Opcodes.CHECKCAST;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.GOTO;
import static org.objectweb.asm.Opcodes.ICONST_0;
import static org.objectweb.asm.Opcodes.ICONST_M1;
import static org.objectweb.asm.Opcodes.IFLT;
import static org.objectweb.asm.Opcodes.ILOAD;
import static org.objectweb.asm.Opcodes.INVOKESPECIAL;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;
import static org.objectweb.asm.Opcodes.IRETURN;
import static org.objectweb.asm.Opcodes.ISTORE;
import static org.objectweb.asm.Opcodes.NEW;
import static org.objectweb.asm.Opcodes.POP;
import static org.objectweb.asm.Opcodes.POP2;
import static org.objectweb.asm.Opcodes.RETURN;

import compilerxyz.main.eval.BindingId;
import compilerxyz.main.eval.JumpKey;
import compilerxyz.main.eval.QExprId;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import compilerxyz.prelude.util.TSet;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

public final class JavaBytecodeSequence implements JavaBytecode {
    public TList<CodeDynamic> children = new TList<>();

    private static final int CHUNK_COST_TARGET = 32000;
    private static final int METHOD_LIMIT = 65535;
    private static final int CHUNK_FRAME_ALOAD = 2;
    private static final int INT_CONST_MAX = 3;
    private static final int ARRAY_ACCESS = 1;
    private static final int STACK_OP = 1;
    private static final int CHECKCAST_SIZE = 3;
    private static final int LONG_BITS_CODEC_MAX = 4;
    private static final int FRAME_LOAD_REF = CHUNK_FRAME_ALOAD + INT_CONST_MAX + ARRAY_ACCESS + CHECKCAST_SIZE;
    private static final int FRAME_LOAD_PRIM = CHUNK_FRAME_ALOAD + INT_CONST_MAX + ARRAY_ACCESS + LONG_BITS_CODEC_MAX;
    private static final int FRAME_LOAD_COST = Math.max(FRAME_LOAD_REF, FRAME_LOAD_PRIM);
    private static final int FRAME_STORE_REF = CHUNK_FRAME_ALOAD + STACK_OP + INT_CONST_MAX + STACK_OP + ARRAY_ACCESS;
    private static final int FRAME_STORE_PRIM = LONG_BITS_CODEC_MAX
            + CHUNK_FRAME_ALOAD
            + STACK_OP
            + STACK_OP
            + INT_CONST_MAX
            + STACK_OP
            + STACK_OP
            + ARRAY_ACCESS;
    private static final int FRAME_STORE_COST = Math.max(FRAME_STORE_REF, FRAME_STORE_PRIM);
    private static final int SWITCH_OPCODE = 1;
    private static final int SWITCH_PAD_MAX = 3;
    private static final int SWITCH_OPERAND = 4;
    private static final int TABLESWITCH_FIXED_MAX = SWITCH_OPCODE + SWITCH_PAD_MAX + 3 * SWITCH_OPERAND;
    private static final int LOOKUPSWITCH_FIXED_MAX = SWITCH_OPCODE + SWITCH_PAD_MAX + 2 * SWITCH_OPERAND;
    private static final JavaDataDescriptor DESC_FRAME_REFS = JvmConstants.DESC_OBJECT.arrayOf();
    private static final JavaDataDescriptor DESC_FRAME_PRIMS = JavaDataDescriptor.DESC_LONG.arrayOf();
    private static final JavaMethodDescriptor CHUNK_DESC = JavaMethodDescriptor.fromParts(
            JavaDataDescriptor.DESC_INT, TList.of(JavaDataDescriptor.DESC_INT, DESC_FRAME_REFS, DESC_FRAME_PRIMS));
    private static final FrameLocals CHUNK_FRAME = new FrameLocals(1, 2);

    public record InitialSlot(BindingId key, boolean wide) {
        public InitialSlot(BindingId key) {
            this(key, false);
        }
    }

    public JavaBytecodeSequence add(CodeDynamic element) {
        if (element == null) return this;
        children.add(element);
        return this;
    }

    private sealed interface Item {
        record Insn(JavaBytecodeInsn n) implements Item {}

        record Land(JavaBytecodeLand n) implements Item {}

        record Jump(JavaBytecodeJump n) implements Item {}

        record Branch(JavaBytecodeBranch n) implements Item {}

        record Return(JavaBytecodeReturn n) implements Item {}

        record Throw(JavaBytecodeThrow n) implements Item {}

        record Line(QExprId loc) implements Item {}

        record RangeLabel(Label label) implements Item {}

        record TryRange(Label start, Label end, JumpKey handler) implements Item {}

        record Cut() implements Item {}
    }

    private enum RegKind {
        STACK,
        LOCAL,
        DEAD,
        PARAM,
        DEFER
    }

    private static final class RegInfo {
        int uses;
        int lastUse = -1;
        int def = -1;
        RegKind kind = RegKind.DEAD;
    }

    private record Prefix(int consumer, int arg) {}

    private record Range(Item.TryRange item, int start, int end, int handler) {}

    public static final class Layout {
        private final TList<Item> flat;
        private final TOrderedMap<JavaBytecodeReg, RegInfo> infos;
        private final IdentityHashMap<JumpKey, Integer> landIndex;
        private final TOrderedMap<JumpKey, TList<JavaBytecodeReg>> landParams;
        private final IdentityHashMap<JumpKey, Boolean> handlerKeys;
        private final int[] chainStart;
        private final TMap<Integer, TList<Prefix>> prefixes;
        private final int[] baseIndex;
        private final TList<Range> ranges;
        private final boolean[] live;
        private final int[] liveCodeBefore;
        private final int indexedEnd;

        private Layout(
                TList<Item> flat,
                TOrderedMap<JavaBytecodeReg, RegInfo> infos,
                IdentityHashMap<JumpKey, Integer> landIndex,
                TOrderedMap<JumpKey, TList<JavaBytecodeReg>> landParams,
                IdentityHashMap<JumpKey, Boolean> handlerKeys,
                int[] chainStart,
                TMap<Integer, TList<Prefix>> prefixes,
                int[] baseIndex,
                TList<Range> ranges,
                boolean[] live,
                int[] liveCodeBefore,
                int indexedEnd) {
            this.flat = flat;
            this.infos = infos;
            this.landIndex = landIndex;
            this.landParams = landParams;
            this.handlerKeys = handlerKeys;
            this.chainStart = chainStart;
            this.prefixes = prefixes;
            this.baseIndex = baseIndex;
            this.ranges = ranges;
            this.live = live;
            this.liveCodeBefore = liveCodeBefore;
            this.indexedEnd = indexedEnd;
        }

        public int size() {
            return flat.size();
        }

        private boolean hasLiveCode(int from, int to) {
            return liveCodeBefore[to] > liveCodeBefore[from];
        }
    }

    private record FrameSlot(boolean reference, int index) {}

    private record FrameLocals(int refs, int prims) {}

    private static final class Chunking {
        private final TList<Integer> starts;
        private final int[] itemChunk;
        private final TMap<Integer, BindingId> indexedSlots;
        private final IdentityHashMap<JavaBytecodeReg, FrameSlot> regs = new IdentityHashMap<>();
        private final TMap<BindingId, FrameSlot> slots = new TMap<>();
        private final IdentityHashMap<JumpKey, Integer> entries = new IdentityHashMap<>();
        private final IdentityHashMap<JumpKey, FrameSlot> excFields = new IdentityHashMap<>();
        private final TList<Integer> entryChunk = new TList<>();
        private final Opt<FrameSlot> result;
        private int refCount;
        private int primCount;

        private Chunking(Layout layout, TList<Integer> starts, TMap<Integer, BindingId> indexedSlots) {
            this.starts = starts;
            this.indexedSlots = indexedSlots;
            var flat = layout.flat;
            int n = flat.size();
            itemChunk = new int[n + 1];
            for (int k = 0; k < starts.size(); k++) {
                int to = k + 1 < starts.size() ? starts.get(k + 1) : n;
                for (int i = starts.get(k); i < to; i++) itemChunk[i] = k;
                entryChunk.add(k);
            }
            itemChunk[n] = starts.size() - 1;
            var jumpSpan = new IdentityHashMap<JumpKey, int[]>();
            Opt<FrameSlot> res = Opt.none();
            for (int i = 0; i < n; i++) {
                if (!layout.live[i]) continue;
                switch (flat.get(i)) {
                    case Item.Jump j -> target(layout, jumpSpan, j.n().jumpKey, i);
                    case Item.Branch b -> target(layout, jumpSpan, b.n().jumpKey, i);
                    case Item.Return r -> {
                        if (r.n().value.optIsSome() && res.optIsNone()) {
                            res = Opt.some(frameSlot(r.n().value.optUnwrap().desc));
                        }
                    }
                    default -> {}
                }
            }
            result = res;
            for (var range : layout.ranges) {
                int handlerChunk = itemChunk[range.handler()];
                int last = itemChunk[Math.max(range.start(), range.end() - 1)];
                for (int k = itemChunk[range.start()]; k <= last; k++) {
                    if (k == handlerChunk) continue;
                    int lo = Math.max(range.start(), starts.get(k));
                    int hi = Math.min(range.end(), k + 1 < starts.size() ? starts.get(k + 1) : n);
                    if (!layout.hasLiveCode(lo, hi)) continue;
                    var key = range.item().handler();
                    entry(layout, key);
                    if (!excFields.containsKey(key)) {
                        var params = mapGet(layout.landParams, key, "handler landing");
                        excFields.put(
                                key, frameSlot(params.size() == 1 ? params.get(0).desc : JvmConstants.DESC_OBJECT));
                    }
                }
            }
            for (var e : layout.infos.entrySet()) {
                var info = e.getValue();
                if (info.kind != RegKind.LOCAL) continue;
                if (itemChunk[info.def] != itemChunk[info.lastUse]) regs.put(e.getKey(), frameSlot(e.getKey().desc));
            }
            for (var e : layout.landParams.entrySet()) {
                int at = mapGet(layout.landIndex, e.getKey(), "landing");
                var span = jumpSpan.get(e.getKey());
                int lo = span == null ? at : Math.min(at, span[0]);
                int hiJump = span == null ? at : span[1];
                for (var p : e.getValue()) {
                    var info = regInfo(layout.infos, p);
                    int hi = Math.max(hiJump, info.lastUse);
                    if (itemChunk[lo] != itemChunk[hi]) regs.put(p, frameSlot(p.desc));
                }
            }
        }

        private void target(Layout layout, IdentityHashMap<JumpKey, int[]> jumpSpan, JumpKey key, int at) {
            var span = jumpSpan.get(key);
            if (span == null) {
                jumpSpan.put(key, new int[] {at, at});
            } else {
                span[0] = Math.min(span[0], at);
                span[1] = Math.max(span[1], at);
            }
            if (itemChunk[at] != itemChunk[mapGet(layout.landIndex, key, "landing")]) entry(layout, key);
        }

        private void entry(Layout layout, JumpKey key) {
            if (entries.containsKey(key)) return;
            entries.put(key, entryChunk.size());
            entryChunk.add(itemChunk[mapGet(layout.landIndex, key, "landing")]);
        }

        private FrameSlot slot(BindingId key, JavaDataDescriptor desc) {
            var existing = slots.getOpt(key);
            if (existing.optIsSome()) return existing.optUnwrap();
            var slot = frameSlot(desc);
            slots.put(key, slot);
            return slot;
        }

        private FrameSlot frameSlot(JavaDataDescriptor desc) {
            if (desc.isReference()) return new FrameSlot(true, refCount++);
            return new FrameSlot(false, primCount++);
        }
    }

    private record Part(Chunking plan, int index) {}

    public static final class Emitted {
        private final MethodNode node;
        private final int[] itemInsnIndex;
        private final IdentityHashMap<LineNumberNode, QExprId> lineLocs;

        private Emitted(MethodNode node, int[] itemInsnIndex, IdentityHashMap<LineNumberNode, QExprId> lineLocs) {
            this.node = node;
            this.itemInsnIndex = itemInsnIndex;
            this.lineLocs = lineLocs;
        }

        TList<QExprId> locs() {
            var seen = new TSet<QExprId>();
            var out = new TList<QExprId>();
            for (var insn : node.instructions) {
                switch (insn) {
                    case LineNumberNode l -> {
                        var loc = mapGet(lineLocs, l, "line");
                        if (seen.add(loc)) out.add(loc);
                    }
                    default -> {}
                }
            }
            return out;
        }

        void bindLines(JavaBytecodeLocTable locTable) {
            for (var insn : node.instructions) {
                switch (insn) {
                    case LineNumberNode l -> l.line = locTable.line(mapGet(lineLocs, l, "line"));
                    default -> {}
                }
            }
        }

        public MethodNode node() {
            return node;
        }

        public int[] itemInsnIndex() {
            return itemInsnIndex;
        }
    }

    public void render(
            JavaClassOutput out,
            int access,
            String name,
            JavaMethodDescriptor desc,
            TList<InitialSlot> initialSlots,
            JavaBytecodeRenderRefs refs,
            String context) {
        try {
            boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
            var paramDescs = new TList<JavaDataDescriptor>();
            if (!isStatic) paramDescs.add(JavaDataDescriptor.fromInternalName(refs.owner()));
            paramDescs.addAll(desc.argumentDescriptors());
            if (paramDescs.size() != initialSlots.size()) {
                throw new IllegalStateException("method " + context + " has " + paramDescs.size()
                        + " parameter locals but " + initialSlots.size() + " initial slots");
            }
            var indexedSlots = new TMap<Integer, BindingId>();
            var paramIndexes = new TList<Integer>(initialSlots.size());
            {
                int index = 0;
                for (int i = 0; i < initialSlots.size(); i++) {
                    if (initialSlots.get(i).wide() != paramDescs.get(i).isWide()) {
                        throw new IllegalStateException(
                                "method " + context + " initial slot " + i + " width does not match its parameter");
                    }
                    indexedSlots.put(index, initialSlots.get(i).key());
                    paramIndexes.add(index);
                    index += paramDescs.get(i).slotWidth();
                }
            }
            var barriers = new boolean[0];
            boolean expand = false;
            while (true) {
                var layout = layout(refs, expand, barriers);
                var flat = layout.flat;
                int n = flat.size();
                var whole = emit(layout, 0, n, initialSlots, refs, Opt.none());
                var offsets = itemOffsets(whole);
                if (offsets[offsets.length - 1] <= METHOD_LIMIT) {
                    var wholePool = JavaClassPool.ofMethod(name, desc, whole.node());
                    var wholeLocs = whole.locs();
                    if (out.main().fits(TList.of(wholePool, refs.fieldsPool()), wholeLocs)) {
                        out.main().place(wholePool, wholeLocs, context);
                        whole.bindLines(out.main().locTable);
                        JavaBytecodeUtils.renderMethodNode(
                                out.main().writer, access, name, desc, whole.node(), context);
                        return;
                    }
                }
                if (!expand) {
                    expand = true;
                    continue;
                }
                var cost = new int[n + 1];
                for (int i = 0; i < n; i++) {
                    cost[i + 1] = cost[i]
                            + offsets[i + 1]
                            - offsets[i]
                            + switch (flat.get(i)) {
                                case Item.Insn ins ->
                                    FRAME_STORE_COST
                                            + FRAME_LOAD_COST * ins.n().args.size();
                                case Item.Jump j ->
                                    8
                                            + (FRAME_LOAD_COST + FRAME_STORE_COST)
                                                    * j.n().args.size();
                                case Item.Branch b ->
                                    8 + FRAME_LOAD_COST * b.n().args.size();
                                case Item.Return r -> 4 + FRAME_LOAD_COST + FRAME_STORE_COST;
                                case Item.Throw t -> FRAME_LOAD_COST;
                                case Item.Land l -> 16 + FRAME_LOAD_COST + FRAME_STORE_COST;
                                case Item.TryRange tr -> 8 + FRAME_STORE_COST;
                                case Item.Line l -> 0;
                                case Item.RangeLabel l -> 0;
                                case Item.Cut c -> 0;
                            };
                }
                var pending = new boolean[n + 1];
                {
                    int minChain = Integer.MAX_VALUE;
                    for (int c = n - 1; c >= 1; c--) {
                        minChain = Math.min(minChain, layout.chainStart[c]);
                        if (minChain < c) pending[c] = true;
                    }
                }
                var forbidden = new boolean[n + 1];
                for (int c = n - 1; c >= 0; c--) {
                    forbidden[c] = switch (flat.get(c)) {
                        case Item.Land l ->
                            layout.handlerKeys.containsKey(l.n().jumpKey) || !layout.live[c] && forbidden[c + 1];
                        case Item.Cut x -> forbidden[c + 1];
                        case Item.Line x -> forbidden[c + 1];
                        case Item.RangeLabel x -> forbidden[c + 1];
                        case Item.TryRange x -> forbidden[c + 1];
                        case Item.Insn x -> !layout.live[c] && forbidden[c + 1];
                        case Item.Jump x -> !layout.live[c] && forbidden[c + 1];
                        case Item.Branch x -> !layout.live[c] && forbidden[c + 1];
                        case Item.Return x -> !layout.live[c] && forbidden[c + 1];
                        case Item.Throw x -> !layout.live[c] && forbidden[c + 1];
                    };
                }
                var starts = new TList<Integer>();
                starts.add(0);
                var nextBarriers = Arrays.copyOf(barriers, Math.max(barriers.length, layout.baseIndex[n] + 1));
                boolean added = false;
                int start = 0;
                while (cost[n] - cost[start] > CHUNK_COST_TARGET) {
                    int clean = -1;
                    int any = -1;
                    for (int c = n - 1; c > start; c--) {
                        if (forbidden[c] || cost[c] - cost[start] > CHUNK_COST_TARGET) continue;
                        if (any < 0) any = c;
                        if (!pending[c]) {
                            clean = c;
                            break;
                        }
                    }
                    int cut = clean >= 0 ? clean : any;
                    if (cut < 0) {
                        throw new IllegalStateException("method body cannot be split: one item exceeds "
                                + CHUNK_COST_TARGET + " bytes after item " + start + "\n"
                                + listing(flat, Math.min(n - 1, start + 1)));
                    }
                    if (clean < 0) {
                        nextBarriers[layout.baseIndex[cut]] = true;
                        added = true;
                    }
                    starts.add(cut);
                    start = cut;
                }
                if (added) {
                    barriers = nextBarriers;
                    continue;
                }
                var plan = new Chunking(layout, starts, indexedSlots);
                var parts = new TList<Emitted>(starts.size());
                for (int k = 0; k < starts.size(); k++) {
                    var part = emit(
                            layout,
                            starts.get(k),
                            chunkEnd(starts, k, n),
                            TList.of(),
                            refs,
                            Opt.some(new Part(plan, k)));
                    var partOffsets = itemOffsets(part);
                    int size = partOffsets[partOffsets.length - 1];
                    if (size > METHOD_LIMIT) {
                        throw new IllegalStateException(
                                "chunk " + k + " exceeds the method size limit after splitting: " + size + " bytes");
                    }
                    parts.add(part);
                }
                int entryLocal = paramIndexes.isEmpty()
                        ? 0
                        : paramIndexes.get(paramIndexes.size() - 1)
                                + paramDescs.get(paramDescs.size() - 1).slotWidth();
                var frame = new FrameLocals(entryLocal + 1, entryLocal + 2);
                var mv = new MethodNode(Opcodes.ASM9, access, name, desc.value(), null, null);
                var code = new TList<AbstractInsnNode>();
                code.add(intConst(plan.refCount));
                code.add(new TypeInsnNode(Opcodes.ANEWARRAY, JvmConstants.INTNAME_OBJECT.value()));
                code.add(new VarInsnNode(ASTORE, frame.refs()));
                code.add(intConst(plan.primCount));
                code.add(JavaDataDescriptor.DESC_LONG.arrayNewInsn());
                code.add(new VarInsnNode(ASTORE, frame.prims()));
                for (int i = 0; i < initialSlots.size(); i++) {
                    var slot = plan.slots.getOpt(initialSlots.get(i).key());
                    if (slot.optIsNone()) continue;
                    var paramDesc = paramDescs.get(i);
                    code.add(new VarInsnNode(paramDesc.loadOpcode(), paramIndexes.get(i)));
                    frameStore(code, frame, slot.optUnwrap(), paramDesc);
                }
                for (var insn : code) mv.instructions.add(insn);
                var again = new Label();
                var done = new Label();
                var bad = new Label();
                mv.visitInsn(ICONST_0);
                mv.visitVarInsn(ISTORE, entryLocal);
                mv.visitLabel(again);
                mv.visitVarInsn(ILOAD, entryLocal);
                mv.visitJumpInsn(IFLT, done);
                mv.visitVarInsn(ILOAD, entryLocal);
                var chunkLabels = new Label[starts.size()];
                for (int k = 0; k < chunkLabels.length; k++) chunkLabels[k] = new Label();
                var caseLabels = new Label[plan.entryChunk.size()];
                for (int e = 0; e < caseLabels.length; e++) caseLabels[e] = chunkLabels[plan.entryChunk.get(e)];
                mv.visitTableSwitchInsn(0, caseLabels.length - 1, bad, caseLabels);
                var chunkCalls = new TList<MethodInsnNode>(starts.size());
                for (int k = 0; k < chunkLabels.length; k++) {
                    mv.visitLabel(chunkLabels[k]);
                    mv.visitVarInsn(ILOAD, entryLocal);
                    mv.visitVarInsn(Opcodes.ALOAD, frame.refs());
                    mv.visitVarInsn(Opcodes.ALOAD, frame.prims());
                    var call = new MethodInsnNode(
                            INVOKESTATIC, out.name().value(), name + "$" + k, CHUNK_DESC.value(), false);
                    chunkCalls.add(call);
                    mv.instructions.add(call);
                    mv.visitVarInsn(ISTORE, entryLocal);
                    mv.visitJumpInsn(GOTO, again);
                }
                mv.visitLabel(bad);
                mv.visitTypeInsn(NEW, "java/lang/IllegalStateException");
                mv.visitInsn(DUP);
                mv.visitLdcInsn("chunk driver: no such entry");
                mv.visitMethodInsn(
                        INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false);
                mv.visitInsn(ATHROW);
                mv.visitLabel(done);
                var retDesc = desc.returnDescriptor();
                if (plan.result.optIsSome()) {
                    var tail = new TList<AbstractInsnNode>();
                    frameLoad(tail, frame, plan.result.optUnwrap(), retDesc);
                    for (var insn : tail) mv.instructions.add(insn);
                    mv.visitInsn(retDesc.returnOpcode());
                } else if (retDesc.equals(JavaDataDescriptor.DESC_VOID)) {
                    mv.visitInsn(RETURN);
                } else {
                    mv.visitTypeInsn(NEW, "java/lang/IllegalStateException");
                    mv.visitInsn(DUP);
                    mv.visitLdcInsn("chunk driver: body returned no value");
                    mv.visitMethodInsn(
                            INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false);
                    mv.visitInsn(ATHROW);
                }
                int driverSize = 0;
                for (var insn : mv.instructions) driverSize += insnSize(insn);
                if (driverSize > METHOD_LIMIT) {
                    throw new IllegalStateException("chunk driver of " + context + " exceeds the method size limit: "
                            + driverSize + " bytes for " + starts.size() + " chunks");
                }
                var mainDemand = TList.of(
                        JavaClassPool.ofMethod(name, desc, mv),
                        JavaClassPool.ofClassRefs(out.chunkOwnerCandidates(starts.size())),
                        refs.fieldsPool());
                if (!out.main().fits(mainDemand, TList.of())) {
                    throw new IllegalStateException("chunk driver of " + context + " does not fit the class limits of "
                            + out.name().value() + " with " + starts.size() + " chunks");
                }
                for (int k = 0; k < starts.size(); k++) {
                    var part = parts.get(k);
                    var chunkName = name + "$" + k;
                    var chunkContext = context + "$" + k;
                    var partPool = JavaClassPool.ofMethod(chunkName, CHUNK_DESC, part.node());
                    var target = out.placeChunk(partPool, part.locs(), mainDemand, chunkContext);
                    part.bindLines(target.locTable);
                    chunkCalls.get(k).owner = target.name.value();
                    JavaBytecodeUtils.renderMethodNode(
                            target.writer,
                            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                            chunkName,
                            CHUNK_DESC,
                            part.node(),
                            chunkContext);
                }
                out.main().place(JavaClassPool.ofMethod(name, desc, mv), TList.of(), context);
                JavaBytecodeUtils.renderMethodNode(out.main().writer, access, name, desc, mv, context);
                return;
            }
        } catch (RuntimeException e) {
            String dump;
            try {
                var layout = layout(refs, false, new boolean[0]);
                var whole = emit(layout, 0, layout.size(), initialSlots, refs, Opt.none());
                dump = JavaBytecodeUtils.dumpNode(whole.node(), access, desc);
            } catch (RuntimeException dumpFailure) {
                dump = "render: " + dumpFailure.getMessage();
            }
            throw new IllegalStateException("bytecode rendering failed for " + context + ":\n" + dump, e);
        }
    }

    private static int chunkEnd(TList<Integer> starts, int k, int n) {
        return k + 1 < starts.size() ? starts.get(k + 1) : n;
    }

    private static void frameLoad(
            TList<AbstractInsnNode> out, FrameLocals frame, FrameSlot slot, JavaDataDescriptor desc) {
        if (slot.reference() != desc.isReference()) {
            throw new IllegalStateException("frame slot kind does not match " + desc.value());
        }
        if (slot.reference()) {
            out.add(new VarInsnNode(Opcodes.ALOAD, frame.refs()));
            out.add(intConst(slot.index()));
            out.add(new InsnNode(Opcodes.AALOAD));
            if (!desc.equals(JvmConstants.DESC_OBJECT)) {
                out.add(new TypeInsnNode(
                        CHECKCAST, desc.isObject() ? desc.internalName().value() : desc.value()));
            }
        } else {
            out.add(new VarInsnNode(Opcodes.ALOAD, frame.prims()));
            out.add(intConst(slot.index()));
            out.add(new InsnNode(Opcodes.LALOAD));
            desc.longBitsDecode(out);
        }
    }

    private static void frameStore(
            TList<AbstractInsnNode> out, FrameLocals frame, FrameSlot slot, JavaDataDescriptor desc) {
        if (slot.reference() != desc.isReference()) {
            throw new IllegalStateException("frame slot kind does not match " + desc.value());
        }
        if (slot.reference()) {
            out.add(new VarInsnNode(Opcodes.ALOAD, frame.refs()));
            out.add(new InsnNode(Opcodes.SWAP));
            out.add(intConst(slot.index()));
            out.add(new InsnNode(Opcodes.SWAP));
            out.add(new InsnNode(Opcodes.AASTORE));
        } else {
            desc.longBitsEncode(out);
            out.add(new VarInsnNode(Opcodes.ALOAD, frame.prims()));
            out.add(new InsnNode(Opcodes.DUP_X2));
            out.add(new InsnNode(POP));
            out.add(intConst(slot.index()));
            out.add(new InsnNode(Opcodes.DUP_X2));
            out.add(new InsnNode(POP));
            out.add(new InsnNode(Opcodes.LASTORE));
        }
    }

    private static int insnSize(AbstractInsnNode insn) {
        return switch (insn) {
            case LabelNode l -> 0;
            case LineNumberNode l -> 0;
            case FrameNode f -> 0;
            case InsnNode n -> 1;
            case IntInsnNode n -> n.getOpcode() == Opcodes.SIPUSH ? 3 : 2;
            case VarInsnNode n -> n.var < 256 ? 2 : 4;
            case TypeInsnNode n -> 3;
            case FieldInsnNode n -> 3;
            case MethodInsnNode n -> n.getOpcode() == Opcodes.INVOKEINTERFACE ? 5 : 3;
            case InvokeDynamicInsnNode n -> 5;
            case JumpInsnNode n -> 3;
            case LdcInsnNode n -> 3;
            case IincInsnNode n -> n.var < 256 && n.incr >= Byte.MIN_VALUE && n.incr <= Byte.MAX_VALUE ? 3 : 6;
            case TableSwitchInsnNode n -> TABLESWITCH_FIXED_MAX + 4 * n.labels.size();
            case LookupSwitchInsnNode n -> LOOKUPSWITCH_FIXED_MAX + 2 * SWITCH_OPERAND * n.keys.size();
            case MultiANewArrayInsnNode n -> 4;
            default ->
                throw new IllegalStateException(
                        "unsized instruction node " + insn.getClass().getName());
        };
    }

    private static int[] itemOffsets(Emitted emitted) {
        var insns = emitted.node().instructions;
        var at = new int[insns.size() + 1];
        int i = 0;
        int size = 0;
        for (var insn : insns) {
            at[i++] = size;
            size += insnSize(insn);
        }
        at[i] = size;
        var index = emitted.itemInsnIndex();
        var out = new int[index.length + 1];
        for (int k = 0; k < index.length; k++) out[k] = at[index[k]];
        out[index.length] = size;
        return out;
    }

    private Layout layout(JavaBytecodeRenderRefs refs, boolean expand, boolean[] barriers) {
        var base = new TList<Item>();
        final int[] realCount = {0};
        var destStack = new TList<JumpKey>();
        class Runs {
            Opt<JumpKey> dest = Opt.none();
            Opt<Label> start = Opt.none();
            int startCount = 0;

            void boundary(Opt<JumpKey> newDest) {
                if (newDest.optIsNone()
                        ? dest.optIsNone()
                        : dest.optIsSome() && newDest.optUnwrap() == dest.optUnwrap()) {
                    return;
                }
                var here = new Label();
                base.add(new Item.RangeLabel(here));
                if (dest.optIsSome() && startCount != realCount[0]) {
                    base.add(new Item.TryRange(start.optUnwrap(), here, dest.optUnwrap()));
                }
                dest = newDest;
                start = Opt.some(here);
                startCount = realCount[0];
            }
        }
        var runs = new Runs();
        record Frame(Iterator<JavaBytecode> iterator, Opt<JumpKey> guard, Opt<QExprId> line) {}
        var frames = new ArrayDeque<Frame>();
        frames.addLast(new Frame(TList.<JavaBytecode>from(children).iterator(), Opt.none(), Opt.none()));
        while (!frames.isEmpty()) {
            var frame = frames.peekLast();
            if (!frame.iterator().hasNext()) {
                frames.removeLast();
                if (frame.guard().optIsSome()) {
                    destStack.removeLast();
                    runs.boundary(destStack.isEmpty() ? Opt.none() : Opt.some(destStack.get(destStack.size() - 1)));
                }
                if (frame.line().optIsSome()) {
                    var outer = frames.descendingIterator();
                    while (outer.hasNext()) {
                        var enclosing = outer.next().line();
                        if (enclosing.optIsSome()) {
                            pushLine(base, enclosing.optUnwrap());
                            break;
                        }
                    }
                }
                continue;
            }
            var bc = frame.iterator().next();
            switch (bc) {
                case CodeDynamic cd -> {
                    Opt<QExprId> line =
                            switch (cd.loc()) {
                                case CodeLoc.Some some -> Opt.some(some.qExprId());
                                case CodeLoc.Infallible inf -> Opt.none();
                            };
                    if (line.optIsSome()) pushLine(base, line.optUnwrap());
                    frames.addLast(new Frame(TList.<JavaBytecode>of(cd.code()).iterator(), Opt.none(), line));
                }
                case JavaBytecodeSequence s ->
                    frames.addLast(
                            new Frame(TList.<JavaBytecode>from(s.children).iterator(), Opt.none(), Opt.none()));
                case JavaBytecodeInsn n -> {
                    base.add(new Item.Insn(n));
                    realCount[0] += 1;
                }
                case JavaBytecodeLand n -> base.add(new Item.Land(n));
                case JavaBytecodeJump n -> {
                    base.add(new Item.Jump(n));
                    realCount[0] += 1;
                }
                case JavaBytecodeBranch n -> {
                    base.add(new Item.Branch(n));
                    realCount[0] += 1;
                }
                case JavaBytecodeReturn n -> {
                    base.add(new Item.Return(n));
                    realCount[0] += 1;
                }
                case JavaBytecodeThrow n -> {
                    base.add(new Item.Throw(n));
                    realCount[0] += 1;
                }
                case JavaBytecodeDefSet d -> refs.defSet(d.set());
                case JavaBytecodeGuarded g -> {
                    runs.boundary(Opt.some(g.dest));
                    destStack.add(g.dest);
                    frames.addLast(new Frame(TList.<JavaBytecode>of(g.inner).iterator(), Opt.some(g.dest), Opt.none()));
                }
            }
        }
        if (!destStack.isEmpty() || runs.dest.optIsSome()) {
            throw new AssertionError("unbalanced exception-dest guard at end of method body");
        }
        var items = base;
        if (expand) {
            var expanded = new TList<Item>(base.size());
            for (var item : base) {
                switch (item) {
                    case Item.Insn ins -> {
                        switch (ins.n().body) {
                            case JavaBytecodeInsnBody.ArrayNew an -> {
                                var n = ins.n();
                                var length = new JavaBytecodeReg(JavaDataDescriptor.DESC_INT);
                                expanded.add(new Item.Insn(new JavaBytecodeInsn(
                                        TList.of(), Opt.some(length), intConstBody(n.args.size()))));
                                var array = n.out.optUnwrap();
                                expanded.add(new Item.Insn(new JavaBytecodeInsn(
                                        TList.of(length),
                                        Opt.some(array),
                                        new JavaBytecodeInsnBody.ArrayAlloc(an.element()))));
                                for (int i = 0; i < n.args.size(); i++) {
                                    var index = new JavaBytecodeReg(JavaDataDescriptor.DESC_INT);
                                    expanded.add(new Item.Insn(
                                            new JavaBytecodeInsn(TList.of(), Opt.some(index), intConstBody(i))));
                                    expanded.add(new Item.Insn(new JavaBytecodeInsn(
                                            TList.of(array, index, n.args.get(i)),
                                            Opt.none(),
                                            new JavaBytecodeInsnBody.Op(
                                                    an.element().arrayStoreOpcode()))));
                                }
                            }
                            default -> expanded.add(item);
                        }
                    }
                    default -> expanded.add(item);
                }
            }
            items = expanded;
        }
        var flat = new TList<Item>(items.size() + barriers.length);
        for (int i = 0; i < items.size(); i++) {
            if (i < barriers.length && barriers[i]) flat.add(new Item.Cut());
            flat.add(items.get(i));
        }
        var baseIndex = new int[flat.size() + 1];
        {
            int b = 0;
            for (int i = 0; i < flat.size(); i++) {
                baseIndex[i] = b;
                switch (flat.get(i)) {
                    case Item.Cut c -> {}
                    default -> b++;
                }
            }
            baseIndex[flat.size()] = b;
        }

        var infos = new TOrderedMap<JavaBytecodeReg, RegInfo>();
        var landIndex = new IdentityHashMap<JumpKey, Integer>();
        var landParams = new TOrderedMap<JumpKey, TList<JavaBytecodeReg>>();
        var handlerKeys = new IdentityHashMap<JumpKey, Boolean>();
        var barriersBefore = new int[flat.size() + 1];
        for (int i = 0; i < flat.size(); i++) {
            var item = flat.get(i);
            barriersBefore[i + 1] = barriersBefore[i];
            for (var a : argsOf(item)) {
                var info = regInfoOrNew(infos, a);
                info.uses += 1;
                if (i > info.lastUse) info.lastUse = i;
            }
            switch (item) {
                case Item.Insn ins -> {}
                case Item.Land land -> {
                    if (landIndex.containsKey(land.n().jumpKey)) {
                        throw new IllegalStateException("landing emitted twice in one method\n" + listing(flat, i));
                    }
                    landIndex.put(land.n().jumpKey, i);
                    landParams.put(land.n().jumpKey, land.n().params);
                    barriersBefore[i + 1] += 1;
                }
                case Item.Jump j -> barriersBefore[i + 1] += 1;
                case Item.Branch b -> barriersBefore[i + 1] += 1;
                case Item.Return r -> barriersBefore[i + 1] += 1;
                case Item.Throw t -> barriersBefore[i + 1] += 1;
                case Item.Cut c -> barriersBefore[i + 1] += 1;
                case Item.TryRange tr -> handlerKeys.put(tr.handler(), Boolean.TRUE);
                case Item.Line l -> {}
                case Item.RangeLabel l -> {}
            }
        }

        var chainStart = new int[flat.size()];
        var argPos = new int[flat.size()][];
        {
            var stack = new JavaBytecodePendingStack();
            for (int i = 0; i < flat.size(); i++) {
                var item = flat.get(i);
                var args = argsOf(item);
                for (var a : args) {
                    var info = regInfo(infos, a);
                    if (info == null || info.def < 0) {
                        throw new IllegalStateException("register used before its definition\n" + listing(flat, i));
                    }
                }
                int n = args.size();
                int s = 0;
                var pos = new int[n];
                {
                    int next = i;
                    for (int k = n - 1; k >= 0; k--) {
                        var info = regInfo(infos, args.get(k));
                        if (info.kind == RegKind.STACK) {
                            s++;
                            next = chainStart[info.def];
                        }
                        pos[k] = next;
                    }
                }
                boolean inPlace = stack.pendingSize() >= s;
                for (int k = n - 1, cursor = stack.pendingTop() + 1; inPlace && k >= 0; k--) {
                    var info = regInfo(infos, args.get(k));
                    switch (info.kind) {
                        case STACK -> {
                            cursor = stack.pendingLiveBelow(cursor - 1);
                            if (stack.pendingKeyAt(cursor) != args.get(k).key) inPlace = false;
                        }
                        case LOCAL -> {
                            if (info.def >= pos[k]) inPlace = false;
                        }
                        case PARAM -> {}
                        case DEFER -> {}
                        case DEAD -> throw new AssertionError("dead register used");
                    }
                }
                if (inPlace) {
                    for (int k = 0; k < s; k++) stack.pendingPopTop();
                } else {
                    for (var a : args) {
                        var info = regInfo(infos, a);
                        if (info.kind != RegKind.STACK) continue;
                        info.kind = RegKind.LOCAL;
                        stack.pendingRemove(a.key);
                    }
                    for (int k = 0; k < n; k++) pos[k] = i;
                }
                argPos[i] = pos;
                chainStart[i] = n > 0 ? pos[0] : i;
                switch (item) {
                    case Item.Insn ins -> {
                        if (ins.n().out.optIsNone()) break;
                        var o = ins.n().out.optUnwrap();
                        var info = regInfoOrNew(infos, o);
                        if (info.def >= 0) {
                            throw new IllegalStateException("register defined twice\n" + listing(flat, i));
                        }
                        info.def = i;
                        if (info.uses == 0) {
                            info.kind = RegKind.DEAD;
                        } else if (info.uses == 1
                                && switch (ins.n().body) {
                                    case JavaBytecodeInsnBody.Op op ->
                                        ins.n().args.isEmpty();
                                    case JavaBytecodeInsnBody.Node nd -> nd.pureConstantLoad();
                                    case JavaBytecodeInsnBody.External e -> true;
                                    case JavaBytecodeInsnBody.Var v -> false;
                                    case JavaBytecodeInsnBody.VarIndexed v -> false;
                                    case JavaBytecodeInsnBody.New nw -> false;
                                    case JavaBytecodeInsnBody.ArrayNew an -> false;
                                    case JavaBytecodeInsnBody.ArrayAlloc aa -> false;
                                }) {
                            info.kind = RegKind.DEFER;
                        } else if (info.uses == 1 && barriersBefore[info.lastUse] == barriersBefore[i + 1]) {
                            info.kind = RegKind.STACK;
                            stack.pendingPush(o);
                        } else {
                            info.kind = RegKind.LOCAL;
                        }
                    }
                    case Item.Land land -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a landing\n" + listing(flat, i));
                        }
                        for (var p : land.n().params) {
                            var info = regInfoOrNew(infos, p);
                            if (info.def >= 0) {
                                throw new IllegalStateException("landing parameter defined twice\n" + listing(flat, i));
                            }
                            info.def = i;
                            info.kind = RegKind.PARAM;
                        }
                    }
                    case Item.Jump j -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a jump\n" + listing(flat, i));
                        }
                    }
                    case Item.Branch b -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a branch\n" + listing(flat, i));
                        }
                    }
                    case Item.Return r -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a return\n" + listing(flat, i));
                        }
                    }
                    case Item.Throw t -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a throw\n" + listing(flat, i));
                        }
                    }
                    case Item.Cut c -> {
                        if (!stack.pendingIsEmpty()) {
                            throw new AssertionError("operand stack not empty at a chunk cut\n" + listing(flat, i));
                        }
                    }
                    case Item.Line l -> {}
                    case Item.RangeLabel l -> {}
                    case Item.TryRange tr -> {}
                }
            }
            if (!stack.pendingIsEmpty()) {
                throw new AssertionError(
                        "operand stack not empty at end of method body\n" + listing(flat, flat.size() - 1));
            }
        }

        {
            var backEdges = new TList<int[]>();
            for (int i = 0; i < flat.size(); i++) {
                JumpKey key =
                        switch (flat.get(i)) {
                            case Item.Jump j -> j.n().jumpKey;
                            case Item.Branch b -> b.n().jumpKey;
                            default -> null;
                        };
                if (key == null) continue;
                var target = landIndex.get(key);
                if (target == null) {
                    throw new IllegalStateException(
                            "jump to a landing that is not in this method\n" + listing(flat, i));
                }
                if (target < i) backEdges.add(new int[] {target, i});
            }
            boolean changed = true;
            while (changed) {
                changed = false;
                for (var edge : backEdges) {
                    int a = edge[0];
                    int b = edge[1];
                    for (var info : infos.values()) {
                        if (info.kind == RegKind.LOCAL && info.def < a && info.lastUse >= a && info.lastUse < b) {
                            info.lastUse = b;
                            changed = true;
                        }
                    }
                }
            }
        }

        var prefixes = new TMap<Integer, TList<Prefix>>();
        for (int i = 0; i < flat.size(); i++) {
            for (int k = 0; k < argPos[i].length; k++) {
                prefixes.computeIfAbsentT(argPos[i][k], key -> new TList<>()).add(new Prefix(i, k));
            }
        }
        var rangeLabelIndex = new IdentityHashMap<Label, Integer>();
        for (int i = 0; i < flat.size(); i++) {
            switch (flat.get(i)) {
                case Item.RangeLabel l -> rangeLabelIndex.put(l.label(), i);
                default -> {}
            }
        }
        var ranges = new TList<Range>();
        for (var item : flat) {
            switch (item) {
                case Item.TryRange tr ->
                    ranges.add(new Range(
                            tr,
                            mapGet(rangeLabelIndex, tr.start(), "range label"),
                            mapGet(rangeLabelIndex, tr.end(), "range label"),
                            mapGet(landIndex, tr.handler(), "handler landing")));
                default -> {}
            }
        }
        var live = new boolean[flat.size()];
        var liveCodeBefore = new int[flat.size() + 1];
        {
            var liveLands = new IdentityHashMap<JumpKey, Boolean>();
            boolean changed = true;
            while (changed) {
                changed = false;
                boolean fall = true;
                for (int i = 0; i < flat.size(); i++) {
                    var item = flat.get(i);
                    switch (item) {
                        case Item.Land l -> fall = fall || liveLands.containsKey(l.n().jumpKey);
                        default -> {}
                    }
                    live[i] = fall;
                    liveCodeBefore[i + 1] = liveCodeBefore[i];
                    if (!fall) continue;
                    switch (item) {
                        case Item.Insn x -> liveCodeBefore[i + 1] += 1;
                        case Item.Jump j -> {
                            liveCodeBefore[i + 1] += 1;
                            changed |= liveLands.put(j.n().jumpKey, Boolean.TRUE) == null;
                            fall = false;
                        }
                        case Item.Branch b -> {
                            liveCodeBefore[i + 1] += 1;
                            changed |= liveLands.put(b.n().jumpKey, Boolean.TRUE) == null;
                        }
                        case Item.Return r -> {
                            liveCodeBefore[i + 1] += 1;
                            fall = false;
                        }
                        case Item.Throw t -> {
                            liveCodeBefore[i + 1] += 1;
                            fall = false;
                        }
                        case Item.Land l -> {}
                        case Item.Line l -> {}
                        case Item.RangeLabel l -> {}
                        case Item.TryRange tr -> {}
                        case Item.Cut c -> {}
                    }
                }
                for (var range : ranges) {
                    if (liveCodeBefore[range.end()] > liveCodeBefore[range.start()]) {
                        changed |= liveLands.put(range.item().handler(), Boolean.TRUE) == null;
                    }
                }
            }
        }
        int indexedEnd = 0;
        for (var item : flat) {
            switch (item) {
                case Item.Insn ins -> {
                    switch (ins.n().body) {
                        case JavaBytecodeInsnBody.VarIndexed v -> {
                            boolean wide = v.opcode() == Opcodes.LLOAD
                                    || v.opcode() == Opcodes.DLOAD
                                    || v.opcode() == Opcodes.LSTORE
                                    || v.opcode() == Opcodes.DSTORE;
                            indexedEnd = Math.max(indexedEnd, v.index() + (wide ? 2 : 1));
                        }
                        default -> {}
                    }
                }
                default -> {}
            }
        }
        return new Layout(
                flat,
                infos,
                landIndex,
                landParams,
                handlerKeys,
                chainStart,
                prefixes,
                baseIndex,
                ranges,
                live,
                liveCodeBefore,
                indexedEnd);
    }

    private Emitted emit(
            Layout layout,
            int from,
            int to,
            TList<InitialSlot> initialSlots,
            JavaBytecodeRenderRefs refs,
            Opt<Part> part) {
        var flat = layout.flat;
        var infos = layout.infos;
        var landIndex = layout.landIndex;
        var landParams = layout.landParams;
        var handlerKeys = layout.handlerKeys;
        var prefixes = layout.prefixes;
        var slots = new SlotAllocator();
        var fakeDesc = new StringBuilder("(");
        if (part.optIsSome()) {
            slots.permanent(false);
            slots.permanent(false);
            slots.permanent(false);
            fakeDesc.append('I').append(DESC_FRAME_REFS.value()).append(DESC_FRAME_PRIMS.value());
        }
        for (var s : initialSlots) {
            slots.fixed(s.key(), s.wide());
            fakeDesc.append(s.wide() ? "J" : "Ljava/lang/Object;");
        }
        fakeDesc.append(part.optIsSome() ? ")I" : ")V");
        slots.reserveIndexed(layout.indexedEnd);
        var node = new MethodNode(
                Opcodes.ASM9, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "render", fakeDesc.toString(), null, null);
        var labels = new IdentityHashMap<JumpKey, Label>();
        var handlerLabels = new IdentityHashMap<JumpKey, Label>();
        var labelCopies = new IdentityHashMap<Label, Label>();
        var paramSlots = new IdentityHashMap<JavaBytecodeReg, Integer>();
        Function<JavaBytecodeReg, Integer> paramSlot =
                p -> paramSlots.computeIfAbsent(p, q -> slots.permanent(q.desc.isWide()));
        var regSlots = new IdentityHashMap<JavaBytecodeReg, Integer>();
        var segments = new TMap<Integer, TList<TList<AbstractInsnNode>>>();
        var tryRanges = new TList<Item.TryRange>();
        var itemInsnIndex = new int[to - from + 1];
        var lineLocs = new IdentityHashMap<LineNumberNode, QExprId>();
        var startLabel = new Label();
        var endLabel = new Label();
        var exits = new IdentityHashMap<JumpKey, Label>();
        var exitOrder = new TList<JumpKey>();
        int chunk = part.optIsSome() ? part.optUnwrap().index() : -1;
        if (part.optIsSome()) {
            var plan = part.optUnwrap().plan();
            var local = new TList<JumpKey>();
            for (var e : plan.entries.entrySet()) {
                if (plan.itemChunk[mapGet(landIndex, e.getKey(), "landing")] == chunk) local.add(e.getKey());
            }
            if (!local.isEmpty()) {
                local.sort(
                        (x, y) -> Integer.compare(mapGet(plan.entries, x, "entry"), mapGet(plan.entries, y, "entry")));
                var keys = new int[local.size()];
                var targets = new Label[local.size()];
                var stubs = new IdentityHashMap<JumpKey, Label>();
                for (int i = 0; i < local.size(); i++) {
                    var key = local.get(i);
                    keys[i] = mapGet(plan.entries, key, "entry");
                    if (handlerKeys.containsKey(key)) {
                        var stub = new Label();
                        stubs.put(key, stub);
                        targets[i] = stub;
                    } else {
                        targets[i] = labels.computeIfAbsent(key, k -> new Label());
                    }
                }
                node.visitVarInsn(ILOAD, 0);
                node.visitLookupSwitchInsn(startLabel, keys, targets);
                for (var key : local) {
                    var stub = stubs.get(key);
                    if (stub == null) continue;
                    node.visitLabel(stub);
                    frameLoadInto(
                            node,
                            mapGet(plan.excFields, key, "exception field"),
                            exceptionDesc(mapGet(landParams, key, "handler landing")));
                    node.visitJumpInsn(GOTO, handlerLabels.computeIfAbsent(key, k -> new Label()));
                }
            }
            node.visitLabel(startLabel);
        }
        boolean reachable = true;
        for (int i = from; i < to; i++) {
            itemInsnIndex[i - from] = node.instructions.size();
            if (part.optIsSome()
                    && !layout.live[i]
                    && switch (flat.get(i)) {
                        case Item.Insn x -> true;
                        case Item.Land x -> true;
                        case Item.Jump x -> true;
                        case Item.Branch x -> true;
                        case Item.Return x -> true;
                        case Item.Throw x -> true;
                        case Item.Line x -> false;
                        case Item.RangeLabel x -> false;
                        case Item.TryRange x -> false;
                        case Item.Cut x -> false;
                    }) {
                reachable = false;
                continue;
            }
            var scheduledOpt = prefixes.getOpt(i);
            if (scheduledOpt.optIsSome()) {
                var scheduled = scheduledOpt.optUnwrap();
                scheduled.sort((x, y) -> x.consumer() != y.consumer()
                        ? Integer.compare(y.consumer(), x.consumer())
                        : Integer.compare(x.arg(), y.arg()));
                for (var p : scheduled) {
                    var consumer = flat.get(p.consumer());
                    switch (consumer) {
                        case Item.Insn ins -> {
                            for (var n : segmentsOf(segments, p.consumer(), ins.n(), slots, refs, part)
                                    .get(p.arg())) {
                                node.instructions.add(n);
                            }
                        }
                        case Item.Jump j -> {}
                        case Item.Branch b -> {}
                        case Item.Return r -> {}
                        case Item.Throw t -> {}
                        case Item.Land l -> throw new AssertionError("landing has no operands");
                        case Item.Line l -> throw new AssertionError("line marker has no operands");
                        case Item.RangeLabel l -> throw new AssertionError("range label has no operands");
                        case Item.TryRange tr -> throw new AssertionError("try range has no operands");
                        case Item.Cut c -> throw new AssertionError("chunk cut has no operands");
                    }
                    var a = argsOf(consumer).get(p.arg());
                    var info = regInfo(infos, a);
                    switch (info.kind) {
                        case STACK -> {}
                        case PARAM -> {
                            var field = regField(part, a);
                            if (field.optIsSome()) {
                                frameLoadInto(node, field.optUnwrap(), a.desc);
                            } else {
                                node.instructions.add(new VarInsnNode(a.desc.loadOpcode(), paramSlot.apply(a)));
                            }
                        }
                        case LOCAL -> {
                            var field = regField(part, a);
                            if (field.optIsSome()) {
                                frameLoadInto(node, field.optUnwrap(), a.desc);
                                break;
                            }
                            var slot = regSlots.get(a);
                            if (slot == null) throw new IllegalStateException("register read before it was stored");
                            node.instructions.add(new VarInsnNode(a.desc.loadOpcode(), slot));
                        }
                        case DEFER -> {
                            var def = ((Item.Insn) flat.get(info.def)).n();
                            for (var pn : segmentsOf(segments, info.def, def, slots, refs, part)
                                    .get(0)) node.instructions.add(pn);
                        }
                        case DEAD -> throw new AssertionError("dead register used");
                    }
                }
            }
            var item = flat.get(i);
            var args = argsOf(item);
            switch (item) {
                case Item.Insn ins -> {
                    var n = ins.n();
                    var outInfo = n.out.optIsSome() ? regInfo(infos, n.out.optUnwrap()) : null;
                    if (outInfo != null && outInfo.kind == RegKind.DEFER) {
                        break;
                    }
                    if (outInfo != null
                            && outInfo.kind == RegKind.DEAD
                            && switch (n.body) {
                                case JavaBytecodeInsnBody.Var v -> true;
                                case JavaBytecodeInsnBody.VarIndexed v -> true;
                                case JavaBytecodeInsnBody.External e -> true;
                                case JavaBytecodeInsnBody.Op o -> n.args.isEmpty();
                                case JavaBytecodeInsnBody.Node nd -> nd.pureConstantLoad();
                                case JavaBytecodeInsnBody.New nw -> false;
                                case JavaBytecodeInsnBody.ArrayNew an -> false;
                                case JavaBytecodeInsnBody.ArrayAlloc aa -> false;
                            }) {
                        break;
                    }
                    for (var pn : segmentsOf(segments, i, n, slots, refs, part).get(args.size()))
                        node.instructions.add(pn);
                    if (outInfo != null) {
                        var o = n.out.optUnwrap();
                        switch (outInfo.kind) {
                            case DEAD -> node.instructions.add(new InsnNode(o.desc.isWide() ? POP2 : POP));
                            case LOCAL -> {
                                var field = regField(part, o);
                                if (field.optIsSome()) {
                                    frameStoreInto(node, field.optUnwrap(), o.desc);
                                    break;
                                }
                                int slot = slots.alloc(o.desc.isWide());
                                regSlots.put(o, slot);
                                node.instructions.add(new VarInsnNode(o.desc.storeOpcode(), slot));
                            }
                            case STACK -> {}
                            case DEFER -> throw new AssertionError("deferred instruction emitted in place");
                            case PARAM -> throw new AssertionError("instruction output marked as a parameter");
                        }
                    }
                }
                case Item.Land land -> {
                    var key = land.n().jumpKey;
                    if (handlerKeys.containsKey(key)) {
                        if (reachable) {
                            throw new IllegalStateException(
                                    "exception handler landing is reachable by fall-through\n" + listing(flat, i));
                        }
                        node.visitLabel(handlerLabels.computeIfAbsent(key, k -> new Label()));
                        if (land.n().params.isEmpty()) {
                            node.instructions.add(new InsnNode(POP));
                        } else if (land.n().params.size() == 1) {
                            var p = land.n().params.get(0);
                            var field = regField(part, p);
                            if (field.optIsSome()) {
                                frameStoreInto(node, field.optUnwrap(), p.desc);
                            } else {
                                node.instructions.add(new VarInsnNode(ASTORE, paramSlot.apply(p)));
                            }
                        } else {
                            throw new IllegalStateException(
                                    "exception handler landing must take exactly one parameter\n" + listing(flat, i));
                        }
                    }
                    node.visitLabel(labels.computeIfAbsent(key, k -> new Label()));
                    reachable = true;
                }
                case Item.Jump j -> {
                    var key = j.n().jumpKey;
                    var paramsOpt = landParams.getOpt(key);
                    if (paramsOpt.optIsNone()) throw new IllegalStateException("jump to a land that was never emitted");
                    var params = paramsOpt.optUnwrap();
                    if (params.size() != j.n().args.size()) {
                        throw new IllegalStateException(
                                "jump argument count does not match the landing parameters\n" + listing(flat, i));
                    }
                    for (int k = params.size() - 1; k >= 0; k--) {
                        var p = params.get(k);
                        var field = regField(part, p);
                        if (field.optIsSome()) {
                            frameStoreInto(node, field.optUnwrap(), p.desc);
                        } else {
                            node.instructions.add(new VarInsnNode(p.desc.storeOpcode(), paramSlot.apply(p)));
                        }
                    }
                    if (part.optIsSome()
                            && part.optUnwrap().plan().itemChunk[mapGet(landIndex, key, "landing")] != chunk) {
                        node.instructions.add(intConst(mapGet(part.optUnwrap().plan().entries, key, "entry")));
                        node.instructions.add(new InsnNode(IRETURN));
                    } else {
                        node.visitJumpInsn(GOTO, labels.computeIfAbsent(key, k -> new Label()));
                    }
                    reachable = false;
                }
                case Item.Branch b -> {
                    var key = b.n().jumpKey;
                    Label target;
                    if (part.optIsSome()
                            && part.optUnwrap().plan().itemChunk[mapGet(landIndex, key, "landing")] != chunk) {
                        target = exits.get(key);
                        if (target == null) {
                            target = new Label();
                            exits.put(key, target);
                            exitOrder.add(key);
                        }
                    } else {
                        target = labels.computeIfAbsent(key, k -> new Label());
                    }
                    node.visitJumpInsn(b.n().opcode, target);
                }
                case Item.Return r -> {
                    if (part.optIsSome()) {
                        if (r.n().value.optIsSome()) {
                            frameStoreInto(
                                    node,
                                    part.optUnwrap().plan().result.optUnwrap(),
                                    r.n().value.optUnwrap().desc);
                        }
                        node.instructions.add(new InsnNode(ICONST_M1));
                        node.instructions.add(new InsnNode(IRETURN));
                    } else if (r.n().value.optIsSome()) {
                        node.instructions.add(
                                new InsnNode(r.n().value.optUnwrap().desc.returnOpcode()));
                    } else {
                        node.instructions.add(new InsnNode(RETURN));
                    }
                    reachable = false;
                }
                case Item.Throw t -> {
                    node.instructions.add(new InsnNode(ATHROW));
                    reachable = false;
                }
                case Item.Line l -> {
                    switch (node.instructions.getLast()) {
                        case LineNumberNode previous -> lineLocs.put(previous, l.loc());
                        case null, default -> {
                            var start = new LabelNode();
                            var line = new LineNumberNode(0, start);
                            node.instructions.add(start);
                            node.instructions.add(line);
                            lineLocs.put(line, l.loc());
                        }
                    }
                }
                case Item.RangeLabel l -> node.visitLabel(labelCopy(labelCopies, l.label()));
                case Item.TryRange tr -> tryRanges.add(tr);
                case Item.Cut c -> {}
            }
            for (var a : args) {
                var info = regInfo(infos, a);
                if (info.kind == RegKind.LOCAL && info.lastUse == i) {
                    var slot = regSlots.remove(a);
                    if (slot != null) slots.free(slot, a.desc.isWide());
                }
            }
        }
        itemInsnIndex[to - from] = node.instructions.size();
        if (part.optIsNone()) {
            for (var tr : tryRanges) {
                if (!landIndex.containsKey(tr.handler())) {
                    throw new IllegalStateException("guarded region whose handler landing is not in this method");
                }
                node.visitTryCatchBlock(
                        labelCopy(labelCopies, tr.start()),
                        labelCopy(labelCopies, tr.end()),
                        handlerLabels.computeIfAbsent(tr.handler(), k -> new Label()),
                        null);
            }
            return new Emitted(node, itemInsnIndex, lineLocs);
        }
        var plan = part.optUnwrap().plan();
        node.visitLabel(endLabel);
        if (reachable && chunk + 1 < plan.starts.size()) {
            node.instructions.add(intConst(chunk + 1));
            node.instructions.add(new InsnNode(IRETURN));
        }
        for (var key : exitOrder) {
            node.visitLabel(exits.get(key));
            node.instructions.add(intConst(mapGet(plan.entries, key, "entry")));
            node.instructions.add(new InsnNode(IRETURN));
        }
        var removedAt = new TList<Integer>();
        var tailNode = node.instructions.getLast();
        int tailAt = node.instructions.size() - 1;
        while (tailNode != null) {
            var before = tailNode.getPrevious();
            switch (tailNode) {
                case LabelNode l -> {}
                case LineNumberNode l -> {
                    node.instructions.remove(tailNode);
                    removedAt.add(tailAt);
                }
                default -> before = null;
            }
            tailNode = before;
            tailAt--;
        }
        for (int k = 0; k < itemInsnIndex.length; k++) {
            int shift = 0;
            for (var removed : removedAt) {
                if (removed < itemInsnIndex[k]) shift++;
            }
            itemInsnIndex[k] -= shift;
        }
        var realBefore = new int[node.instructions.size() + 1];
        {
            int real = 0;
            int at = 0;
            for (var insn : node.instructions) {
                realBefore[at++] = real;
                switch (insn) {
                    case LabelNode l -> {}
                    case LineNumberNode l -> {}
                    case FrameNode f -> {}
                    default -> real++;
                }
            }
            realBefore[at] = real;
        }
        var catchExits = new IdentityHashMap<JumpKey, Label>();
        for (var range : layout.ranges) {
            if (range.start() >= to || range.end() <= from) continue;
            int lo = Math.max(range.start(), from);
            int hi = Math.min(range.end(), to);
            if (!layout.hasLiveCode(lo, hi)) continue;
            if (realBefore[itemInsnIndex[hi - from]] == realBefore[itemInsnIndex[lo - from]]) continue;
            var key = range.item().handler();
            Label handler;
            if (plan.itemChunk[range.handler()] == chunk) {
                handler = handlerLabels.computeIfAbsent(key, k -> new Label());
            } else {
                handler = catchExits.get(key);
                if (handler == null) {
                    handler = new Label();
                    catchExits.put(key, handler);
                    node.visitLabel(handler);
                    frameStoreInto(
                            node,
                            mapGet(plan.excFields, key, "exception field"),
                            exceptionDesc(mapGet(landParams, key, "handler landing")));
                    node.instructions.add(intConst(mapGet(plan.entries, key, "entry")));
                    node.instructions.add(new InsnNode(IRETURN));
                }
            }
            node.visitTryCatchBlock(
                    range.start() >= from ? labelCopy(labelCopies, range.item().start()) : startLabel,
                    range.end() < to ? labelCopy(labelCopies, range.item().end()) : endLabel,
                    handler,
                    null);
        }
        return new Emitted(node, itemInsnIndex, lineLocs);
    }

    private static JavaDataDescriptor exceptionDesc(TList<JavaBytecodeReg> handlerParams) {
        return handlerParams.size() == 1 ? handlerParams.get(0).desc : JvmConstants.DESC_OBJECT;
    }

    private static void frameLoadInto(MethodNode node, FrameSlot slot, JavaDataDescriptor desc) {
        var out = new TList<AbstractInsnNode>();
        frameLoad(out, CHUNK_FRAME, slot, desc);
        for (var insn : out) node.instructions.add(insn);
    }

    private static void frameStoreInto(MethodNode node, FrameSlot slot, JavaDataDescriptor desc) {
        var out = new TList<AbstractInsnNode>();
        frameStore(out, CHUNK_FRAME, slot, desc);
        for (var insn : out) node.instructions.add(insn);
    }

    private static Opt<FrameSlot> regField(Opt<Part> part, JavaBytecodeReg reg) {
        if (part.optIsNone()) return Opt.none();
        var field = part.optUnwrap().plan().regs.get(reg);
        return field == null ? Opt.none() : Opt.some(field);
    }

    private static Label labelCopy(IdentityHashMap<Label, Label> copies, Label label) {
        return copies.computeIfAbsent(label, k -> new Label());
    }

    private static <K, V> V mapGet(Map<K, V> map, K key, String what) {
        var found = map.get(key);
        if (found == null) throw new IllegalStateException(what + " is not in this layout");
        return found;
    }

    private static <K, V> V mapGet(TOrderedMap<K, V> map, K key, String what) {
        var found = map.getOpt(key);
        if (found.optIsNone()) throw new IllegalStateException(what + " is not in this layout");
        return found.optUnwrap();
    }

    private static void pushLine(TList<Item> flat, QExprId loc) {
        if (!flat.isEmpty()) {
            switch (flat.get(flat.size() - 1)) {
                case Item.Line l -> flat.removeAt(flat.size() - 1);
                default -> {}
            }
        }
        flat.add(new Item.Line(loc));
    }

    private static TList<JavaBytecodeReg> argsOf(Item item) {
        return switch (item) {
            case Item.Insn ins -> ins.n().args;
            case Item.Jump j -> j.n().args;
            case Item.Branch b -> b.n().args;
            case Item.Return r -> r.n().value.optIsSome() ? TList.of(r.n().value.optUnwrap()) : new TList<>();
            case Item.Throw t -> TList.of(t.n().exception);
            case Item.Land l -> new TList<>();
            case Item.Line l -> new TList<>();
            case Item.RangeLabel l -> new TList<>();
            case Item.TryRange tr -> new TList<>();
            case Item.Cut c -> new TList<>();
        };
    }

    private static TList<TList<AbstractInsnNode>> segmentsOf(
            TMap<Integer, TList<TList<AbstractInsnNode>>> cache,
            int index,
            JavaBytecodeInsn n,
            SlotAllocator slots,
            JavaBytecodeRenderRefs refs,
            Opt<Part> part) {
        var existingOpt = cache.getOpt(index);
        if (existingOpt.optIsSome()) {
            var existing = existingOpt.optUnwrap();
            return existing;
        }
        int argc = n.args.size();
        var segs = new TList<TList<AbstractInsnNode>>(argc + 1);
        for (int i = 0; i <= argc; i++) segs.add(new TList<>());
        switch (n.body) {
            case JavaBytecodeInsnBody.Op o -> segs.get(argc).add(new InsnNode(o.opcode()));
            case JavaBytecodeInsnBody.Node nd -> segs.get(argc).add(nd.node().clone(new IdentityHashMap<>()));
            case JavaBytecodeInsnBody.Var v -> {
                if (part.optIsSome()) {
                    frameAccess(
                            segs.get(argc),
                            n,
                            v.opcode(),
                            part.optUnwrap().plan().slot(v.slot(), varDesc(n, v.opcode())));
                    break;
                }
                boolean wide = v.opcode() == Opcodes.LLOAD
                        || v.opcode() == Opcodes.DLOAD
                        || v.opcode() == Opcodes.LSTORE
                        || v.opcode() == Opcodes.DSTORE;
                segs.get(argc).add(new VarInsnNode(v.opcode(), slots.named(v.slot(), wide)));
            }
            case JavaBytecodeInsnBody.VarIndexed v -> {
                if (part.optIsSome()) {
                    var plan = part.optUnwrap().plan();
                    var key = plan.indexedSlots.getOpt(v.index());
                    if (key.optIsNone()) {
                        throw new IllegalStateException(
                                "indexed local " + v.index() + " is not a parameter of the split method");
                    }
                    frameAccess(segs.get(argc), n, v.opcode(), plan.slot(key.optUnwrap(), varDesc(n, v.opcode())));
                    break;
                }
                segs.get(argc).add(new VarInsnNode(v.opcode(), v.index()));
            }
            case JavaBytecodeInsnBody.External e -> {
                var field = refs.external(e.entry());
                segs.get(argc)
                        .add(new FieldInsnNode(
                                Opcodes.GETSTATIC, field.owner.value(), field.name, field.descriptor.value()));
            }
            case JavaBytecodeInsnBody.New nw -> {
                segs.get(0).add(new TypeInsnNode(NEW, nw.klass().value()));
                segs.get(0).add(new InsnNode(DUP));
                segs.get(argc)
                        .add(new MethodInsnNode(
                                INVOKESPECIAL,
                                nw.klass().value(),
                                "<init>",
                                nw.ctor().value(),
                                false));
            }
            case JavaBytecodeInsnBody.ArrayNew an -> {
                segs.get(0).add(intConst(argc));
                segs.get(0).add(an.element().arrayNewInsn());
                for (int i = 0; i < argc; i++) {
                    if (i > 0) segs.get(i).add(new InsnNode(an.element().arrayStoreOpcode()));
                    segs.get(i).add(new InsnNode(DUP));
                    segs.get(i).add(intConst(i));
                }
                if (argc > 0) segs.get(argc).add(new InsnNode(an.element().arrayStoreOpcode()));
            }
            case JavaBytecodeInsnBody.ArrayAlloc aa ->
                segs.get(argc).add(aa.element().arrayNewInsn());
        }
        cache.put(index, segs);
        return segs;
    }

    private static JavaDataDescriptor varDesc(JavaBytecodeInsn n, int opcode) {
        return JavaBytecodeUtils.isLoadOpcode(opcode) ? n.out.optUnwrap().desc : n.args.get(0).desc;
    }

    private static void frameAccess(TList<AbstractInsnNode> out, JavaBytecodeInsn n, int opcode, FrameSlot slot) {
        if (JavaBytecodeUtils.isLoadOpcode(opcode)) {
            frameLoad(out, CHUNK_FRAME, slot, varDesc(n, opcode));
        } else {
            frameStore(out, CHUNK_FRAME, slot, varDesc(n, opcode));
        }
    }

    private static JavaBytecodeInsnBody intConstBody(int value) {
        if (value >= -1 && value <= 5) return new JavaBytecodeInsnBody.Op(Opcodes.ICONST_0 + value);
        return new JavaBytecodeInsnBody.Node(intConst(value), true);
    }

    private static AbstractInsnNode intConst(int value) {
        if (value >= -1 && value <= 5) return new InsnNode(Opcodes.ICONST_0 + value);
        if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) return new IntInsnNode(Opcodes.BIPUSH, value);
        if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) return new IntInsnNode(Opcodes.SIPUSH, value);
        return new LdcInsnNode(value);
    }

    private static final class SlotAllocator {
        private final TMap<BindingId, Integer> named = new TMap<>();
        private final TList<Integer> freeNarrow = new TList<>();
        private final TList<Integer> freeWide = new TList<>();
        private int next;

        void fixed(BindingId key, boolean wide) {
            named.put(key, next);
            next += wide ? 2 : 1;
        }

        int named(BindingId key, boolean wide) {
            var existingOpt = named.getOpt(key);
            if (existingOpt.optIsSome()) {
                var existing = existingOpt.optUnwrap();
                return existing;
            }
            int index = next;
            named.put(key, index);
            next += wide ? 2 : 1;
            return index;
        }

        void reserveIndexed(int end) {
            if (end > next) next = end;
        }

        int permanent(boolean wide) {
            int index = next;
            next += wide ? 2 : 1;
            return index;
        }

        int alloc(boolean wide) {
            var pool = wide ? freeWide : freeNarrow;
            if (!pool.isEmpty()) return pool.removeLast();
            return permanent(wide);
        }

        void free(int index, boolean wide) {
            (wide ? freeWide : freeNarrow).add(index);
        }
    }

    static String listing(TList<Item> flat, int upTo) {
        var out = new StringBuilder();
        for (int k = Math.max(0, upTo - 60); k <= upTo && k < flat.size(); k++) {
            var item = flat.get(k);
            out.append('#')
                    .append(k)
                    .append(' ')
                    .append(
                            switch (item) {
                                case Item.Insn ins -> {
                                    var n = ins.n();
                                    var sb = new StringBuilder();
                                    if (n.out.optIsSome())
                                        sb.append(regName(n.out.optUnwrap())).append(" = ");
                                    sb.append(
                                            switch (n.body) {
                                                case JavaBytecodeInsnBody.Op o -> "op " + o.opcode();
                                                case JavaBytecodeInsnBody.Node nd ->
                                                    nd.node().getClass().getSimpleName()
                                                            + switch (nd.node()) {
                                                                case MethodInsnNode m ->
                                                                    " " + m.owner + "." + m.name + m.desc;
                                                                case LdcInsnNode l -> " " + l.cst;
                                                                default -> "";
                                                            };
                                                case JavaBytecodeInsnBody.Var v ->
                                                    "var " + v.opcode() + " " + System.identityHashCode(v.slot());
                                                case JavaBytecodeInsnBody.VarIndexed v ->
                                                    "var " + v.opcode() + " #" + v.index();
                                                case JavaBytecodeInsnBody.New nw -> "new " + nw.klass();
                                                case JavaBytecodeInsnBody.ArrayNew an ->
                                                    "newarray " + an.element().value();
                                                case JavaBytecodeInsnBody.ArrayAlloc aa ->
                                                    "arrayalloc " + aa.element().value();
                                                case JavaBytecodeInsnBody.External e ->
                                                    "external "
                                                            + e.entry()
                                                                    .descriptor()
                                                                    .value();
                                            });
                                    sb.append('(');
                                    for (int i = 0; i < n.args.size(); i++) {
                                        if (i > 0) sb.append(", ");
                                        sb.append(regName(n.args.get(i)));
                                    }
                                    sb.append(')');
                                    yield sb.toString();
                                }
                                case Item.Land l ->
                                    "land " + System.identityHashCode(l.n().jumpKey) + " " + regNames(l.n().params);
                                case Item.Jump j ->
                                    "jump " + System.identityHashCode(j.n().jumpKey) + " " + regNames(j.n().args);
                                case Item.Branch b ->
                                    "branch " + b.n().opcode + " " + System.identityHashCode(b.n().jumpKey) + " "
                                            + regNames(b.n().args);
                                case Item.Return r ->
                                    "return "
                                            + (r.n().value.optIsSome()
                                                    ? regName(r.n().value.optUnwrap())
                                                    : "");
                                case Item.Throw t -> "throw " + regName(t.n().exception);
                                case Item.Line l -> "line " + l.loc();
                                case Item.RangeLabel l -> "range-label";
                                case Item.TryRange tr -> "try-range -> " + System.identityHashCode(tr.handler());
                                case Item.Cut c -> "cut";
                            })
                    .append('\n');
        }
        return out.toString();
    }

    private static String regNames(TList<JavaBytecodeReg> regs) {
        var sb = new StringBuilder("[");
        for (int i = 0; i < regs.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(regName(regs.get(i)));
        }
        return sb.append(']').toString();
    }

    private static String regName(JavaBytecodeReg r) {
        return "r" + Integer.toHexString(System.identityHashCode(r)) + ":" + r.desc.value();
    }

    private static RegInfo regInfo(TOrderedMap<JavaBytecodeReg, RegInfo> infos, JavaBytecodeReg reg) {
        var info = infos.getOpt(reg);
        if (info.optIsNone()) throw new IllegalStateException("register has no allocation info");
        return info.optUnwrap();
    }

    private static RegInfo regInfoOrNew(TOrderedMap<JavaBytecodeReg, RegInfo> infos, JavaBytecodeReg reg) {
        var existing = infos.getOpt(reg);
        if (existing.optIsSome()) return existing.optUnwrap();
        var info = new RegInfo();
        infos.put(reg, info);
        return info;
    }
}
