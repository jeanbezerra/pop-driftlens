package com.porto.ciops.coa.pop.driftlens.kubernetes.controller;

import com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes.PlatformQueryException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = KubernetesController.class)
public class KubernetesExceptionHandler {
  @ExceptionHandler(PlatformQueryException.class)
  public ProblemDetail provider(PlatformQueryException failure) {
    var problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_GATEWAY,
            "Não foi possível consultar a Platform API do Dynatrace. Verifique conexão, permissões"
                + " e limites.");
    problem.setProperty("code", failure.getMessage());
    return problem;
  }
}
