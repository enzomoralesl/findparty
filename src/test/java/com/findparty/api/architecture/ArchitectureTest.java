package com.findparty.api.architecture;

import jakarta.persistence.Entity;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Garante as regras do MVC em camadas descritas no CLAUDE.md. */
@AnalyzeClasses(packages = "com.findparty.api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..repository..")
            .because("controller só delega ao service");

    @ArchTest
    static final ArchRule controllersDoNotUseEntities = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().areAnnotatedWith(Entity.class)
            .because("controllers expõem só DTOs (enums do domínio são permitidos)");

    /**
     * A regra acima não enxerga uma entidade que só passa pelo controller (recebida de um método e entregue a
     * outro). Esta fecha a brecha: nenhum método chamado por um controller recebe ou devolve uma entidade.
     */
    @ArchTest
    static final ArchRule controllersDoNotHandleEntities = classes()
            .that().resideInAPackage("..controller..")
            .should(notCallMethodsThatExchangeEntities())
            .because("as entidades não saem da camada de service");

    @ArchTest
    static final ArchRule dtosDoNotUseEntities = noClasses()
            .that().resideInAPackage("..dto..")
            .should().dependOnClassesThat().areAnnotatedWith(Entity.class)
            .because("DTOs são a View da API e não podem vazar entidades");

    @ArchTest
    static final ArchRule repositoriesDoNotUseServices = noClasses()
            .that().resideInAPackage("..repository..")
            .should().dependOnClassesThat().resideInAnyPackage("..service..", "..controller..");

    @ArchTest
    static final ArchRule servicesDoNotUseControllers = noClasses()
            .that().resideInAPackage("..service..")
            .should().dependOnClassesThat().resideInAPackage("..controller..");

    private static ArchCondition<JavaClass> notCallMethodsThatExchangeEntities() {
        return new ArchCondition<>("not call methods that receive or return JPA entities") {
            @Override
            public void check(JavaClass controller, ConditionEvents events) {
                for (JavaMethodCall call : controller.getMethodCallsFromSelf()) {
                    boolean returnsEntity = call.getTarget().getRawReturnType().isAnnotatedWith(Entity.class);
                    boolean receivesEntity = call.getTarget().getRawParameterTypes().stream()
                            .anyMatch(type -> type.isAnnotatedWith(Entity.class));
                    if (returnsEntity || receivesEntity) {
                        events.add(SimpleConditionEvent.violated(call,
                                call.getDescription() + " troca uma entidade com o controller"));
                    }
                }
            }
        };
    }
}
