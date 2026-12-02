package dev.javadoctor;

import java.util.Set;
import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTMethodCall;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTThisExpression;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.JModifier;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;

public final class SpringRequiresNewSelfInvocationRule extends AbstractJavaRulechainRule {
    private static final Set<String> STEREOTYPES = Set.of(
            "org.springframework.stereotype.Component",
            "org.springframework.stereotype.Service",
            "org.springframework.stereotype.Repository",
            "org.springframework.stereotype.Controller",
            "org.springframework.web.bind.annotation.RestController",
            "org.springframework.context.annotation.Configuration");

    public SpringRequiresNewSelfInvocationRule() {
        super(ASTMethodCall.class);
    }

    @Override
    public Object visit(ASTMethodCall call, Object data) {
        var receiver = call.getQualifier();
        if (receiver != null && !(receiver instanceof ASTThisExpression self && self.getQualifier() == null)) {
            return null;
        }
        if (call.getOverloadSelectionInfo().isFailed()) {
            return null;
        }
        var symbol = call.getMethodType().getSymbol();
        var target = symbol.tryGetNode();
        var callerType = call.ancestors(ASTTypeDeclaration.class).first();
        if (symbol.isStatic() || !(target instanceof ASTMethodDeclaration declaration) || callerType == null
                || !isBeanCandidate(callerType)
                || declaration.ancestors(ASTTypeDeclaration.class).first() != callerType
                || !callerType.getDeclaredAnnotations().any(annotation -> STEREOTYPES.contains(annotationName(annotation)))) {
            return null;
        }
        if (declaration.getDeclaredAnnotations().any(SpringRequiresNewSelfInvocationRule::requiresNew)) {
            asCtx(data).addViolation(call);
        }
        return null;
    }

    private static boolean isBeanCandidate(ASTTypeDeclaration type) {
        return (type.isRegularClass() || type.isRecord())
                && !type.hasModifiers(JModifier.ABSTRACT)
                && !type.isLocal()
                && (!type.isNested() || type.hasModifiers(JModifier.STATIC));
    }

    private static boolean requiresNew(ASTAnnotation annotation) {
        if (!annotationName(annotation).equals("org.springframework.transaction.annotation.Transactional")) {
            return false;
        }
        var propagation = annotation.getAttribute("propagation");
        return propagation instanceof ASTNamedReferenceExpr reference
                && reference.getReferencedSym() instanceof JFieldSymbol field
                && field.isEnumConstant()
                && !field.getEnclosingClass().isUnresolved()
                && field.getSimpleName().equals("REQUIRES_NEW")
                && field.getEnclosingClass().getBinaryName().equals("org.springframework.transaction.annotation.Propagation");
    }

    private static String annotationName(ASTAnnotation annotation) {
        var symbol = annotation.getTypeMirror().getSymbol();
        return symbol.isUnresolved() ? "" : symbol.getBinaryName();
    }
}
