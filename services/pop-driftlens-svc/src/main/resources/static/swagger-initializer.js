window.onload = function () {
  window.ui = SwaggerUIBundle({
    url: new URL("./api/v1/openapi", window.location.href).pathname,
    dom_id: "#swagger-ui",
    deepLinking: true,
    presets: [SwaggerUIBundle.presets.apis],
    layout: "BaseLayout",
    validatorUrl: null,
    queryConfigEnabled: false,
    persistAuthorization: false
  });
};
