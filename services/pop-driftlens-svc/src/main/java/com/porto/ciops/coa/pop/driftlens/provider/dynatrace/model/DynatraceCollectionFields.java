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

    public static List<CollectionField> kubernetes() {
        return List.of(
                new CollectionField("clusterUid", "Cluster", "text", true, "", "Cluster selecionado na descoberta do ambiente."),
                new CollectionField("namespaces", "Namespaces", "string-list", false, List.of(), "At? 20 namespaces; vazio inclui todos os acess?veis."),
                new CollectionField("lookbackSeconds", "Janela m?vel em segundos", "integer", false, 1800, "De 300 a 86400 segundos, calculada novamente em cada execu??o."),
                new CollectionField("events", "Incluir eventos associados", "boolean", false, true, "Consulta eventos do cluster no per?odo."),
                new CollectionField("stability", "Incluir rein?cios e OOM", "boolean", false, true, "Consulta sinais de estabilidade dos containers."));
    }

    public static List<CollectionField> monitoring() {
        return List.of(new CollectionField("schemas", "Schemas de monitoramento", "string-list", true,
                List.of(), "Informe um schema ID por linha, até 50. Somente os schemas selecionados serão consultados."));
    }
}
