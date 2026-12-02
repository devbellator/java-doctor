package dev.javadoctor;

import java.security.Principal;
import java.util.HashSet;
import java.util.Set;
import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTAssignableExpr.ASTNamedReferenceExpr;
import net.sourceforge.pmd.lang.java.ast.ASTAssignmentExpression;
import net.sourceforge.pmd.lang.java.ast.ASTFieldAccess;
import net.sourceforge.pmd.lang.java.ast.ASTFormalParameter;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTThisExpression;
import net.sourceforge.pmd.lang.java.ast.ASTTypeDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTVariableAccess;
import net.sourceforge.pmd.lang.java.ast.JModifier;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.symbols.JClassSymbol;
import net.sourceforge.pmd.lang.java.symbols.JFieldSymbol;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;

public final class SpringRequestDataInSingletonFieldRule extends AbstractJavaRulechainRule {
    private static final String SCOPE = "org.springframework.context.annotation.Scope";
    private static final Set<String> CONTROLLERS = Set.of(
        "org.springframework.stereotype.Controller",
        "org.springframework.web.bind.annotation.RestController");
    private static final Set<String> MAPPINGS = Set.of(
        "org.springframework.web.bind.annotation.RequestMapping",
        "org.springframework.web.bind.annotation.GetMapping",
        "org.springframework.web.bind.annotation.PostMapping",
        "org.springframework.web.bind.annotation.PutMapping",
        "org.springframework.web.bind.annotation.DeleteMapping",
        "org.springframework.web.bind.annotation.PatchMapping");

    public SpringRequestDataInSingletonFieldRule() {
        super(ASTAssignmentExpression.class);
    }

    @Override
    public Object visit(ASTAssignmentExpression assignment, Object data) {
        if (assignment.isCompound()
            || !(assignment.getRightOperand() instanceof ASTVariableAccess source)
            || !(assignment.getLeftOperand() instanceof ASTNamedReferenceExpr destination)
            || !(destination.getReferencedSym() instanceof JFieldSymbol field)
            || field.isStatic()) {
            return null;
        }
        if (destination instanceof ASTFieldAccess access
            && !(access.getQualifier() instanceof ASTThisExpression self && self.getQualifier() == null)) {
            return null;
        }
        var type = assignment.ancestors(ASTTypeDeclaration.class).first();
        var method = assignment.ancestors(ASTMethodDeclaration.class).first();
        if (type == null || method == null || method.hasModifiers(JModifier.STATIC)
            || method.ancestors(ASTTypeDeclaration.class).first() != type
            || !field.getEnclosingClass().equals(type.getSymbol())
            || !isSingletonControllerCandidate(type)
            || !method.getDeclaredAnnotations().any(annotation -> MAPPINGS.contains(annotationName(annotation)))) {
            return null;
        }
        var sourceSymbol = source.getReferencedSym();
        var variable = sourceSymbol == null ? null : sourceSymbol.tryGetNode();
        if (variable == null || !(variable.getParent() instanceof ASTFormalParameter parameter)
            || parameter.ancestors(ASTMethodDeclaration.class).first() != method) {
            return null;
        }
        if (TypeTestUtil.isA(Principal.class, parameter)
            || TypeTestUtil.isA("org.springframework.web.context.request.WebRequest", parameter)) {
            asCtx(data).addViolation(assignment);
        }
        return null;
    }

    private static boolean isSingletonControllerCandidate(ASTTypeDeclaration type) {
        if (!type.isRegularClass() || type.hasModifiers(JModifier.ABSTRACT) || type.isLocal()
            || (type.isNested() && !type.hasModifiers(JModifier.STATIC))
            || !type.getDeclaredAnnotations().any(annotation -> CONTROLLERS.contains(annotationName(annotation)))) {
            return false;
        }
        for (var annotation : type.getDeclaredAnnotations()) {
            if (SCOPE.equals(annotationName(annotation))) {
                var value = annotation.getAttribute("value");
                var scopeName = annotation.getAttribute("scopeName");
                if ((value != null && !isSingletonScopeName(value.getConstValue()))
                    || (scopeName != null && !isSingletonScopeName(scopeName.getConstValue()))) {
                    return false;
                }
            } else if (hasScopeMetaAnnotation(annotation.getTypeMirror().getSymbol(), new HashSet<>())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSingletonScopeName(Object value) {
        return "".equals(value) || "singleton".equals(value);
    }

    private static boolean hasScopeMetaAnnotation(JClassSymbol annotation, Set<String> visited) {
        if (annotation.isUnresolved() || !visited.add(annotation.getBinaryName())) {
            return false;
        }
        for (var metaAnnotation : annotation.getDeclaredAnnotations()) {
            if (SCOPE.equals(metaAnnotation.getBinaryName())
                || hasScopeMetaAnnotation(metaAnnotation.getAnnotationSymbol(), visited)) {
                return true;
            }
        }
        return false;
    }

    private static String annotationName(ASTAnnotation annotation) {
        var symbol = annotation.getTypeMirror().getSymbol();
        return symbol.isUnresolved() ? "" : symbol.getBinaryName();
    }
}
