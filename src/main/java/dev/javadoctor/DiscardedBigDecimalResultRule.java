package dev.javadoctor;

import java.util.Set;
import net.sourceforge.pmd.lang.java.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.JClassType;

public final class DiscardedBigDecimalResultRule extends AbstractJavaRulechainRule {
    private static final Set<String> OPERATIONS = Set.of("add", "subtract", "multiply");

    public DiscardedBigDecimalResultRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall call, Object data) {
        if (!(call.getParent() instanceof ASTExpressionStatement)
                || !OPERATIONS.contains(call.getMethodName())
                || call.getOverloadSelectionInfo().isFailed()) {
            return null;
        }
        var method = call.getMethodType();
        var parameters = method.getFormalParameters();
        if (method.getSymbol().getEnclosingClass().getBinaryName().equals("java.math.BigDecimal")
                && parameters.size() == 1
                && parameters.get(0) instanceof JClassType parameter
                && parameter.getSymbol().getBinaryName().equals("java.math.BigDecimal")) {
            asCtx(data).addViolation(call);
        }
        return null;
    }
}
