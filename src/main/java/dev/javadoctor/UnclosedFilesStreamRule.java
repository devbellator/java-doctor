package dev.javadoctor;

import java.nio.file.Files;
import java.util.Set;
import java.util.stream.BaseStream;
import net.sourceforge.pmd.lang.java.ast.ASTExpression;
import net.sourceforge.pmd.lang.java.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTVariableDeclarator;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

public final class UnclosedFilesStreamRule extends AbstractJavaRulechainRule {
    private static final Set<String> FACTORIES = Set.of("lines", "list", "walk", "find");
    private static final Set<String> TERMINALS = Set.of(
            "allMatch", "anyMatch", "average", "collect", "count", "findAny", "findFirst",
            "forEach", "forEachOrdered", "max", "min", "noneMatch", "reduce", "sum",
            "summaryStatistics", "toArray", "toList");

    public UnclosedFilesStreamRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall call, Object data) {
        if (FACTORIES.contains(call.getMethodName()) && !call.getOverloadSelectionInfo().isFailed()
                && TypeTestUtil.isDeclaredInClass(Files.class, call.getMethodType()) && leavesOpen(call)) {
            asCtx(data).addViolation(call);
        }
        return null;
    }

    private static boolean leavesOpen(ASTMethodCall factory) {
        var pipeline = followPipeline(factory);
        if (consumedOrDiscarded(pipeline)) return true;
        if (!(pipeline.getParent() instanceof ASTVariableDeclarator variable)
                || variable.getInitializer() != pipeline) return false;
        var id = variable.getVarId();
        return id.isLocalVariable() && !id.isResourceDeclaration() && id.getLocalUsages().stream()
                .allMatch(use -> consumedOrDiscarded(followPipeline(use)));
    }

    private static ASTExpression followPipeline(ASTExpression stream) {
        while (stream.getParent() instanceof ASTMethodCall call && call.getQualifier() == stream
                && !TERMINALS.contains(call.getMethodName()) && isStreamMethod(call)
                && TypeTestUtil.isA(BaseStream.class, call)) {
            stream = call;
        }
        return stream;
    }

    private static boolean consumedOrDiscarded(ASTExpression stream) {
        return stream.getParent() instanceof ASTExpressionStatement
                || stream.getParent() instanceof ASTMethodCall call && call.getQualifier() == stream
                && TERMINALS.contains(call.getMethodName()) && isStreamMethod(call);
    }

    private static boolean isStreamMethod(ASTMethodCall call) {
        return !call.getOverloadSelectionInfo().isFailed()
                && TypeTestUtil.isA(BaseStream.class, call.getMethodType().getDeclaringType());
    }
}
