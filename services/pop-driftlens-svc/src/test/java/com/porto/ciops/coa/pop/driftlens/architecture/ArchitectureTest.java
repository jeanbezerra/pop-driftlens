package com.porto.ciops.coa.pop.driftlens.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

class ArchitectureTest {
    private static final JavaClasses APPLICATION =
            new ClassFileImporter()
                    .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                    .importPackages("com.porto.ciops.coa.pop.driftlens");

    @Test
    void productionTypesMustBeTopLevel() {
        APPLICATION.forEach(
                type -> {
                    assertThat(type.reflect().isMemberClass()).as(type.getName()).isFalse();
                    assertThat(type.reflect().isAnonymousClass()).as(type.getName()).isFalse();
                    assertThat(type.reflect().isLocalClass()).as(type.getName()).isFalse();
                });
    }

    @Test
    void controllersMustDelegatePersistence() {
        noClasses()
                .that()
                .resideInAPackage("..controller..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("..repository..", "org.springframework.jdbc..")
                .check(APPLICATION);
        classes()
                .that()
                .areAnnotatedWith(RestController.class)
                .should()
                .resideInAPackage("..controller..")
                .check(APPLICATION);
    }

    @Test
    void servicesMustNotUseJdbc() {
        noClasses()
                .that()
                .resideInAPackage("..service..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("org.springframework.jdbc..")
                .check(APPLICATION);
        classes()
                .that()
                .areAnnotatedWith(Service.class)
                .should()
                .resideInAPackage("..service..")
                .check(APPLICATION);
    }

    @Test
    void modelsAndDtosMustNotDependOnApplicationOrPersistence() {
        noClasses()
                .that()
                .resideInAnyPackage("..model..", "..dto..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "..controller..",
                        "..repository..",
                        "..service..",
                        "org.springframework.jdbc..")
                .check(APPLICATION);
    }

    @Test
    void repositoriesMustOwnDatabaseAccess() {
        noClasses()
                .that()
                .resideOutsideOfPackage("..repository..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("org.springframework.jdbc..")
                .check(APPLICATION);
        classes()
                .that()
                .haveSimpleNameEndingWith("Repository")
                .should()
                .beAnnotatedWith(Repository.class)
                .check(APPLICATION);
    }

    @Test
    void productionDependenciesMustUseConstructorInjection() {
        noFields().should().beAnnotatedWith(Autowired.class).check(APPLICATION);
        noMethods().should().beAnnotatedWith(Autowired.class).check(APPLICATION);
    }
}
