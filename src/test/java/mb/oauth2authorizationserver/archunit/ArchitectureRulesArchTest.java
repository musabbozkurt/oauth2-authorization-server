package mb.oauth2authorizationserver.archunit;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaCodeUnitAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.properties.CanBeAnnotated;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleName;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameContaining;
import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.metaAnnotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

@AnalyzeClasses(packages = ArchitectureRulesArchTest.DEFAULT_PACKAGE)
class ArchitectureRulesArchTest {

    static final String DEFAULT_PACKAGE = "mb.oauth2authorizationserver";

    @ArchTest
    static final ArchRule controllers_have_controller_suffix = classes()
            .that().areAnnotatedWith(RestController.class).or().areAnnotatedWith(Controller.class)
            .should().haveSimpleNameEndingWith("Controller");

    @ArchTest
    static final ArchRule service_implementations_have_impl_suffix = classes()
            .that().areAnnotatedWith(Service.class).and().haveSimpleNameContaining("Impl")
            .should().haveSimpleNameEndingWith("Impl");

    @ArchTest
    static final ArchRule services_have_service_suffix = classes()
            .that().areAnnotatedWith(Service.class)
            .and().resideOutsideOfPackages("..security..", "..impl..")
            .and().haveSimpleNameNotContaining("Impl")
            .should().haveSimpleNameEndingWith("Service")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule services_in_implementation_packages_have_impl_suffix = classes()
            .that().areAnnotatedWith(Service.class)
            .and().resideInAnyPackage("..security.builder.impl..", "..security.service.impl..", "..service.impl..")
            .should().haveSimpleNameEndingWith("Impl");

    @ArchTest
    static final ArchRule security_providers_have_provider_suffix = classes()
            .that().areAnnotatedWith(Service.class).and().resideInAPackage("..security.provider..")
            .should().haveSimpleNameEndingWith("Provider");

    @ArchTest
    static final ArchRule repositories_have_repository_suffix = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().haveSimpleNameEndingWith("Repository");

    @ArchTest
    static final ArchRule no_system_out = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule no_java_util_logging = GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule no_deprecated_api = GeneralCodingRules.DEPRECATED_API_SHOULD_NOT_BE_USED;

    // Jackson 3 keeps the annotations in com.fasterxml.jackson.annotation, so only core and databind are banned.
    @ArchTest
    static final ArchRule jackson_3_only = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("com.fasterxml.jackson.core..", "com.fasterxml.jackson.databind..")
            .because("AGENTS.md says Spring Boot 4 uses Jackson 3 (tools.jackson)");

    private static final String PACKAGE_CONTROLLER = "..controller..";
    @ArchTest
    static final ArchRule controllers_reside_in_controller_packages = classes()
            .that().areAnnotatedWith(RestController.class).or().areAnnotatedWith(Controller.class)
            .should().resideInAPackage(PACKAGE_CONTROLLER);

    private static final String PACKAGE_SERVICE = "..service..";

    @ArchTest
    static final ArchRule services_reside_in_service_or_security_packages = classes()
            .that().areAnnotatedWith(Service.class)
            .should().resideInAnyPackage(PACKAGE_SERVICE, "..config.security.builder.impl..", "..config.security.provider..");

    @ArchTest
    static final ArchRule service_packages_do_not_access_controller_packages = noClasses()
            .that().resideInAPackage(PACKAGE_SERVICE)
            .should().dependOnClassesThat().resideInAPackage(PACKAGE_CONTROLLER);

    private static final String PACKAGE_REPOSITORY = "..repository..";

    @ArchTest
    static final ArchRule layers_respect_dependency_boundaries = layeredArchitecture()
            .consideringAllDependencies()
            .layer("Config").definedBy("..config..")
            .layer("Security").definedBy("..config.security..")
            .layer("Controller").definedBy(PACKAGE_CONTROLLER)
            .layer("Service").definedBy(PACKAGE_SERVICE)
            .layer("Repository").definedBy(PACKAGE_REPOSITORY)
            .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller", "Security", "Config")
            .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service", "Security", "Config")
            .ignoreDependency(simpleNameContaining("__BeanFactoryRegistrations"), JavaClass.Predicates.resideInAnyPackage(PACKAGE_CONTROLLER, PACKAGE_SERVICE, PACKAGE_REPOSITORY))
            .ignoreDependency(simpleNameContaining("__BeanDefinitions"), JavaClass.Predicates.resideInAnyPackage(PACKAGE_CONTROLLER, PACKAGE_SERVICE, PACKAGE_REPOSITORY))
            .ignoreDependency(JavaClass.Predicates.assignableTo(simpleName("OAuth2AuthenticationFlowIntegrationTest")), JavaClass.Predicates.resideInAPackage(PACKAGE_REPOSITORY))
            .ignoreDependency(JavaClass.Predicates.assignableTo(simpleName("PqcPasswordFlowIntegrationTest")), JavaClass.Predicates.resideInAPackage(PACKAGE_REPOSITORY));

    @ArchTest
    static final ArchRule repositories_reside_in_repository_packages = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAPackage(PACKAGE_REPOSITORY);

    @ArchTest
    static final ArchRule repository_packages_do_not_access_service_packages = noClasses()
            .that().resideInAPackage(PACKAGE_REPOSITORY)
            .should().dependOnClassesThat().resideInAPackage(PACKAGE_SERVICE);

    private static final Set<String> NULLABILITY_ANNOTATION_NAMES = Set.of("NonNull", "Nullable", "NullMarked", "NullUnmarked");
    private static final DescribedPredicate<JavaClass> PRODUCTION_CLASSES =
            new DescribedPredicate<>("production classes") {
                @Override
                public boolean test(JavaClass javaClass) {
                    var source = javaClass.getSource().orElseThrow(() -> new IllegalStateException("Missing source location for " + javaClass.getName()));
                    return new ImportOption.DoNotIncludeTests().includes(Location.of(source.getUri()));
                }
            };

    @ArchTest
    static final ArchRule enums_reside_in_enum_or_exception_packages = classes()
            .that(PRODUCTION_CLASSES).and().areEnums()
            .and().doNotHaveFullyQualifiedName("mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform$ApprovalMode")
            .should().resideInAnyPackage("..enums", "..exception..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule requests_reside_in_request_or_controller_packages = classes()
            .that(PRODUCTION_CLASSES)
            .and().haveNameMatching(".*Request")
            .and().doNotHaveFullyQualifiedName("mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform$ProductApprovalRequest")
            .should().resideInAnyPackage("..request..", PACKAGE_CONTROLLER)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule responses_reside_in_response_controller_or_exception_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveNameMatching(".*Response")
            .should().resideInAnyPackage("..response..", PACKAGE_CONTROLLER, "..exception..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule utilities_reside_in_utility_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveNameMatching(".*Utils")
            .should().resideInAnyPackage("..util..", "..utils..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule configs_reside_in_config_or_request_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveNameMatching(".*Config")
            .should().resideInAnyPackage("..config..", "..request..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule legacy_dates_are_only_used_by_security_service = noClasses()
            .that(PRODUCTION_CLASSES)
            .and().doNotHaveFullyQualifiedName(DEFAULT_PACKAGE + ".service.impl.SecurityServiceImpl")
            .should().dependOnClassesThat().areAssignableTo(Date.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule constants_reside_in_constants_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveSimpleNameEndingWith("Constants")
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().resideInAPackage("..constants")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controller_names_reside_in_controller_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveSimpleNameEndingWith("Controller")
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().resideInAPackage(PACKAGE_CONTROLLER)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repository_names_reside_in_repository_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveSimpleNameEndingWith("Repository")
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().resideInAPackage(PACKAGE_REPOSITORY)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule specifications_reside_in_specification_packages = classes()
            .that(PRODUCTION_CLASSES).and().haveSimpleNameEndingWith("Specification")
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().resideInAPackage("..specification")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule entities_reside_in_entity_packages = classes()
            .that(PRODUCTION_CLASSES).and().areAnnotatedWith(Entity.class)
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().resideInAPackage("..data.entity..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule test_methods_are_not_disabled = noMethods()
            .that().areDeclaredInClassesThat(not(PRODUCTION_CLASSES))
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().beMetaAnnotatedWith(Disabled.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule production_fields_are_not_autowired = noFields()
            .that().areDeclaredInClassesThat(PRODUCTION_CLASSES)
            .should().beMetaAnnotatedWith(Autowired.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule spring_configurations_have_config_or_properties_suffix = classes()
            .that(PRODUCTION_CLASSES).and().areMetaAnnotatedWith(Configuration.class)
            .and().areNotMetaAnnotatedWith(SpringBootApplication.class)
            .should().haveNameMatching(".*(Config|Properties)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controller_names_are_annotated_with_controller = classes()
            .that(PRODUCTION_CLASSES).and().areNotInterfaces()
            .and().haveNameMatching(".+Controller")
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().beMetaAnnotatedWith(Controller.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule spring_repositories_have_repository_suffix = classes()
            .that(PRODUCTION_CLASSES).and().areMetaAnnotatedWith(Repository.class)
            .should().haveNameMatching(".+Repository")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule repositories_do_not_depend_on_services = noClasses()
            .that(PRODUCTION_CLASSES).and().areMetaAnnotatedWith(Repository.class)
            .should().dependOnClassesThat().areMetaAnnotatedWith(Service.class)
            .allowEmptyShould(true);

    private static final DescribedPredicate<CanBeAnnotated> CONTROLLERS = metaAnnotatedWith(Controller.class).or(metaAnnotatedWith(RestController.class));

    @ArchTest
    static final ArchRule spring_controllers_have_controller_suffix = classes()
            .that(PRODUCTION_CLASSES).and(CONTROLLERS)
            .should().haveNameMatching(".+Controller")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controllers_do_not_depend_on_other_controllers = noClasses()
            .that(PRODUCTION_CLASSES).and(CONTROLLERS)
            .should().dependOnClassesThat(not(JavaClass.Predicates.ANNOTATIONS).and(CONTROLLERS))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule services_do_not_depend_on_controllers = noClasses()
            .that(PRODUCTION_CLASSES).and().areMetaAnnotatedWith(Service.class)
            .should().dependOnClassesThat(CONTROLLERS)
            .allowEmptyShould(true);

    private static final DescribedPredicate<CanBeAnnotated> TEST_METHODS = metaAnnotatedWith(Test.class).or(metaAnnotatedWith(ParameterizedTest.class));

    @ArchTest
    static final ArchRule test_methods_are_package_private = methods()
            .that().areDeclaredInClassesThat(not(PRODUCTION_CLASSES))
            .and(TEST_METHODS).and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .and().areDeclaredInClassesThat().areNotInterfaces()
            .should().bePackagePrivate()
            .allowEmptyShould(true);

    private static final ArchCondition<JavaClass> USE_ONLY_JSPECIFY_NULLABILITY =
            new ArchCondition<>("use only JSpecify nullability annotations") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    checkNullabilityAnnotations(javaClass, javaClass.getAnnotations(), javaClass.getName(), events);
                    for (var field : javaClass.getFields()) {
                        checkNullabilityAnnotations(javaClass, field.getAnnotations(), field.getFullName(), events);
                    }
                    for (var codeUnit : javaClass.getCodeUnits()) {
                        checkNullabilityAnnotations(javaClass, codeUnit.getAnnotations(), codeUnit.getFullName(), events);
                        for (var parameter : codeUnit.getParameters()) {
                            checkNullabilityAnnotations(javaClass, parameter.getAnnotations(), "Parameter of " + codeUnit.getFullName(), events);
                        }
                    }
                }
            };

    @ArchTest
    static final ArchRule nullability_annotations_are_jspecify_only = classes()
            .that(PRODUCTION_CLASSES).should(USE_ONLY_JSPECIFY_NULLABILITY)
            .allowEmptyShould(true);

    private static final ArchCondition<JavaMethod> CONTAIN_ASSERTIONS_OR_VERIFICATIONS =
            new ArchCondition<>("contain assertions or verifications") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    if (!containsAssertionOrVerification(method)) {
                        events.add(SimpleConditionEvent.violated(method, method.getFullName() + " does not assert or verify anything"));
                    }
                }
            };

    @ArchTest
    static final ArchRule test_methods_contain_assertions_or_verifications = methods()
            .that().areDeclaredInClassesThat(not(PRODUCTION_CLASSES))
            .and(TEST_METHODS).and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should(CONTAIN_ASSERTIONS_OR_VERIFICATIONS)
            .allowEmptyShould(true);

    private static void checkNullabilityAnnotations(JavaClass javaClass,
                                                    Set<? extends JavaAnnotation<?>> annotations,
                                                    String location, ConditionEvents events) {
        for (var annotation : annotations) {
            var annotationType = annotation.getRawType();
            if (NULLABILITY_ANNOTATION_NAMES.contains(annotationType.getSimpleName()) && !annotationType.getPackageName().equals("org.jspecify.annotations")) {
                events.add(SimpleConditionEvent.violated(javaClass, location + " uses @" + annotationType.getName() + " - only org.jspecify.annotations should be used"));
            }
        }
    }

    private static boolean containsAssertionOrVerification(JavaMethod method) {
        var pending = new ArrayDeque<JavaCodeUnit>();
        var visited = new HashSet<JavaCodeUnit>();
        pending.add(method);
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            if (!visited.add(current)) {
                continue;
            }
            var accesses = Stream.concat(current.getMethodCallsFromSelf().stream(), current.getMethodReferencesFromSelf().stream()).toList();
            for (var access : accesses) {
                if (isAssertionOrVerification(access)) {
                    return true;
                }
                access.getTarget().resolveMember().ifPresent(pending::addLast);
            }
        }
        return false;
    }

    private static boolean isAssertionOrVerification(JavaCodeUnitAccess<?> access) {
        return isAssertionOrVerification(access.getTargetOwner().getName(), access.getName())
                || access.getTarget().resolveMember()
                .map(member -> isAssertionOrVerification(member.getOwner().getName(), access.getName()))
                .orElse(false)
                || access.getName().equals("check") && access.getTargetOwner().isAssignableTo(ArchRule.class);
    }

    private static boolean isAssertionOrVerification(String owner, String name) {
        return switch (owner) {
            case "org.junit.jupiter.api.Assertions",
                 "org.hamcrest.MatcherAssert",
                 "org.assertj.core.api.Assertions",
                 "com.google.common.truth.Truth",
                 "com.microsoft.playwright.assertions.PlaywrightAssertions",
                 "io.cucumber.java.en.Then",
                 "io.cucumber.java.en.Given" -> true;
            case "org.mockito.Mockito" -> name.startsWith("verify") || name.equals("inOrder") || name.equals("capture");
            case "org.springframework.test.web.servlet.ResultActions" ->
                    name.equals("andExpect") || name.equals("andExpectAll");
            case "com.enofex.taikai.Taikai" -> name.equals("check") || name.equals("checkAll");
            default -> false;
        };
    }
}
