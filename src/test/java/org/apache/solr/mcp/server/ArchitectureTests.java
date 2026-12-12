/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.solr.mcp.server;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.enofex.taikai.Taikai;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;

/**
 * Executable architecture and convention rules, complementing {@link ModularityTests} (module
 * boundaries). AGENTS.md explains the rules; this test is what enforces them, for people and coding
 * agents alike.
 *
 * <p>If a rule fails, fix the code. Do not delete, disable or loosen a rule to get a green build; a
 * change to a rule is a change to the quality policy and needs its own explanation and review.
 *
 * <p>Ordered first (see {@code junit-platform.properties}) so a structural mistake is reported
 * before the Testcontainers suite runs. This is a pure bytecode analysis (ArchUnit): no Spring
 * context is started and no Solr is needed. It is disabled in the native test binary because
 * classpath scanning does not work under GraalVM's closed world. Taikai and ArchUnit are test-only
 * dependencies; nothing from them ships.
 */
@Order(1)
@DisabledInNativeImage
class ArchitectureTests {

  private static final String BASE_PACKAGE = "org.apache.solr.mcp.server";

  @Test
  void codeFollowsJavaSpringAndTestConventions() {
    Taikai.builder()
        .namespace(BASE_PACKAGE)
        .java(
            java ->
                java
                    // STDIO transport: stdout carries the MCP JSON-RPC stream, so one stray
                    // println corrupts the protocol.
                    .noUsageOfSystemOutOrErr()
                    .methodsShouldNotDeclareGenericExceptions()
                    .utilityClassesShouldBeFinalAndHavePrivateConstructor()
                    .imports(imports -> imports.shouldHaveNoCycles())
                    .naming(
                        naming ->
                            naming
                                .classesShouldNotMatch(".*Impl")
                                .interfacesShouldNotHavePrefixI()))
        .spring(
            spring ->
                spring
                    .noAutowiredFields()
                    .noInjectionIntoStaticFields()
                    .boot(boot -> boot.applicationClassShouldResideInPackage(BASE_PACKAGE)))
        // A disabled test is a gate that has been switched off; see AGENTS.md.
        .test(
            test ->
                test.junit(
                    junit ->
                        junit
                            .classesShouldNotBeAnnotatedWithDisabled()
                            .methodsShouldNotBeAnnotatedWithDisabled()))
        .build()
        .checkAll();
  }

  /**
   * Spring Boot 4 uses Jackson 3 ({@code tools.jackson}); only the annotations stay in Jackson 2.
   */
  @Test
  void productionCodeUsesJackson3() {
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("com.fasterxml.jackson.databind..", "com.fasterxml.jackson.core..")
        .because("Spring Boot 4 uses Jackson 3: import tools.jackson.* instead")
        .check(productionClasses());
  }

  /** Spring Modulith, Taikai and ArchUnit verify the code; none of them may ship in the server. */
  @Test
  void productionCodeDoesNotDependOnVerificationLibraries() {
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "org.springframework.modulith..", "com.tngtech.archunit..", "com.enofex.taikai..")
        .because("these are test-scope dependencies and must not reach the shipped classpath")
        .check(productionClasses());
  }

  private static JavaClasses productionClasses() {
    return new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages(BASE_PACKAGE);
  }
}
