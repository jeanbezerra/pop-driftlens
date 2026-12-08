package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.model;

import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionField;
import java.util.List;

public final class DynatraceCollectionFields {
    private DynatraceCollectionFields() {}

    public static List<CollectionField> entities(boolean ownership) {
        var from = new CollectionField("from", "Janela de descoberta", "text", false, "now-2h",
                "Período considerado na busca de entidades. Ex.: now-2h ou now-1d.");
        return ownership ? List.of(from, new CollectionField("ownershipEnabled", "Coletar responsabilidade",
                "boolean", false, false, "Consulta também os times e identificadores de ownership. Requer acesso aos Settings correspondentes.")) : List.of(from);
    }

    public static List<CollectionField> monitoring() {
        return List.of(new CollectionField("schemas", "Schemas de monitoramento", "string-list", true,
                List.of(), "Informe um schema ID por linha, até 50. Somente os schemas selecionados serão consultados."));
    }
}
