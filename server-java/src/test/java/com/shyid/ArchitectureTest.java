package com.shyid;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Map;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.shyid")
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllers_jobs_and_consumers_must_not_depend_on_mappers =
            noClasses()
                    .that().resideInAnyPackage("..controller..", "..job..", "..consumer..")
                    .should().dependOnClassesThat().resideInAPackage("..mapper..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule public_service_methods_must_not_take_raw_maps =
            methods()
                    .that().areDeclaredInClassesThat().resideInAPackage("..service..")
                    .and().arePublic()
                    .should().notHaveRawParameterTypes(Map.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule public_service_methods_must_not_return_raw_maps =
            methods()
                    .that().areDeclaredInClassesThat().resideInAPackage("..service..")
                    .and().arePublic()
                    .should().notHaveRawReturnType(Map.class)
                    .allowEmptyShould(true);
}
