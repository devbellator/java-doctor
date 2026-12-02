package dev.javadoctor;

import java.net.http.HttpClient;
import java.util.concurrent.CompletableFuture;
import net.sourceforge.pmd.lang.java.ast.ASTForInit;
import net.sourceforge.pmd.lang.java.ast.ASTForeachStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLoopStatement;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTReturnStatement;
import net.sourceforge.pmd.lang.java.ast.ASTThrowStatement;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.ast.ReturnScopeNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

public final class HttpSendAsyncJoinInLoopRule extends AbstractJavaRulechainRule {
    public HttpSendAsyncJoinInLoopRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall call, Object data) {
        if ("join".equals(call.getMethodName()) && call.getQualifier() instanceof ASTMethodCall send
                && "sendAsync".equals(send.getMethodName()) && !send.getOverloadSelectionInfo().isFailed()
                && TypeTestUtil.isDeclaredInClass(HttpClient.class, send.getMethodType())
                && !call.getOverloadSelectionInfo().isFailed()
                && TypeTestUtil.isDeclaredInClass(CompletableFuture.class, call.getMethodType())
                && repeatsInLoop(call)) {
            asCtx(data).addViolation(call);
        }
        return null;
    }

    private static boolean repeatsInLoop(JavaNode child) {
        for (var parent : child.ancestors()) {
            if (parent instanceof ReturnScopeNode || parent instanceof ASTTypeDeclaration
                    || parent instanceof ASTReturnStatement || parent instanceof ASTThrowStatement) return false;
            boolean runsOnce = child instanceof ASTForInit
                    || parent instanceof ASTForeachStatement each && child == each.getIterableExpr();
            if (parent instanceof ASTLoopStatement && !runsOnce) return true;
            child = parent;
        }
        return false;
    }
}
