package dev.javadoctor;

import net.sourceforge.pmd.lang.java.ast.ASTBlock;
import net.sourceforge.pmd.lang.java.ast.ASTCatchClause;
import net.sourceforge.pmd.lang.java.ast.ASTConstructorCall;
import net.sourceforge.pmd.lang.java.ast.ASTContinueStatement;
import net.sourceforge.pmd.lang.java.ast.ASTEmptyStatement;
import net.sourceforge.pmd.lang.java.ast.ASTExpressionStatement;
import net.sourceforge.pmd.lang.java.ast.ASTIfStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLabeledStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLocalClassStatement;
import net.sourceforge.pmd.lang.java.ast.ASTLocalVariableDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTLoopStatement;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTStatement;
import net.sourceforge.pmd.lang.java.ast.ASTSwitchFallthroughBranch;
import net.sourceforge.pmd.lang.java.ast.ASTSynchronizedStatement;
import net.sourceforge.pmd.lang.java.ast.ASTTryStatement;
import net.sourceforge.pmd.lang.java.ast.ASTVariableDeclarator;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.types.InvocationMatcher;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

public final class SwallowedInterruptedExceptionRule extends AbstractJavaRulechainRule {
    private static final InvocationMatcher INTERRUPT = InvocationMatcher.parse("java.lang.Thread#interrupt()");
    private static final InvocationMatcher CURRENT_THREAD = InvocationMatcher.parse("java.lang.Thread#currentThread()");

    public SwallowedInterruptedExceptionRule() {
        super(ASTCatchClause.class);
    }

    @Override
    public Object visit(ASTCatchClause clause, Object data) {
        var caught = clause.getParameter().getAllExceptionTypes()
                .filter(type -> TypeTestUtil.isExactlyA(InterruptedException.class, type)).first();
        if (caught != null && isEmptyHandler(clause.getBody()) && workFollows(clause)) {
            asCtx(data).addViolation(caught);
        }
        return null;
    }

    private static boolean isEmptyHandler(ASTBlock block) {
        return block.toStream().all(statement -> statement instanceof ASTEmptyStatement
                || statement instanceof ASTBlock nested && isEmptyHandler(nested));
    }

    private static boolean workFollows(ASTCatchClause clause) {
        for (JavaNode node = clause; node != null; node = node.getParent()) {
            var parent = node.getParent();
            if (parent instanceof ASTBlock || parent instanceof ASTSwitchFallthroughBranch) {
                for (var next = node.getNextSibling(); next instanceof ASTStatement sibling; next = next.getNextSibling()) {
                    var statement = firstAction(sibling);
                    if (statement != null) return resumesWork(statement);
                }
            } else if (parent instanceof ASTLoopStatement loop) {
                if (mayRepeat(loop)) return true;
            } else if (parent instanceof ASTTryStatement enclosingTry) {
                if (hasFinallyWork(enclosingTry)) return false;
            } else if (!(parent instanceof ASTIfStatement || parent instanceof ASTCatchClause
                    || parent instanceof ASTSynchronizedStatement || parent instanceof ASTLabeledStatement)) {
                return false;
            }
        }
        return false;
    }

    private static ASTStatement firstAction(ASTStatement statement) {
        if (statement instanceof ASTBlock block) {
            for (var child : block) {
                var first = firstAction(child);
                if (first != null) return first;
            }
            return null;
        }
        if (statement instanceof ASTEmptyStatement || statement instanceof ASTLocalClassStatement
                || statement instanceof ASTLocalVariableDeclaration local && local.children(ASTVariableDeclarator.class)
                        .none(SwallowedInterruptedExceptionRule::initializerCallsCode)) return null;
        return statement;
    }

    private static boolean initializerCallsCode(ASTVariableDeclarator variable) {
        var initializer = variable.getInitializer();
        return initializer instanceof ASTConstructorCall
                || initializer instanceof ASTMethodCall call && !CURRENT_THREAD.matchesCall(call);
    }

    private static boolean resumesWork(ASTStatement statement) {
        if (statement instanceof ASTExpressionStatement expression) {
            return !(expression.getExpr() instanceof ASTMethodCall call && INTERRUPT.matchesCall(call));
        }
        if (statement instanceof ASTContinueStatement jump && jump.getTarget() instanceof ASTLoopStatement loop) {
            for (var parent : jump.ancestors()) {
                if (parent == loop) return mayRepeat(loop);
                if (parent instanceof ASTTryStatement enclosingTry && hasFinallyWork(enclosingTry)) return false;
            }
        }
        return statement instanceof ASTLocalVariableDeclaration;
    }

    private static boolean mayRepeat(ASTLoopStatement loop) {
        var condition = loop.getCondition();
        return condition == null || !Boolean.FALSE.equals(condition.getConstValue());
    }

    private static boolean hasFinallyWork(ASTTryStatement statement) {
        var cleanup = statement.getFinallyClause();
        return cleanup != null && !isEmptyHandler(cleanup.getBody());
    }
}
