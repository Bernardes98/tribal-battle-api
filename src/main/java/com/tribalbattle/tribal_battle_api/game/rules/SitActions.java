package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.List;

/** Turns a request a sitter made into a short line the account owner can read. */
public final class SitActions {

    private SitActions() {
    }

    private record Rule(String method, String suffix, String label) {
    }

    /** First match wins; a null label means the request changes nothing worth showing. */
    private static final List<Rule> RULES = List.of(
            new Rule("POST", "/commands/preview", null),
            new Rule("POST", "/simulate", null),
            new Rule("POST", "/achievements/seen", null),
            new Rule("POST", "/tribe-chat/read", null),
            new Rule("POST", "/reports/read-all", null),
            new Rule("POST", "/build", "Mandou construir um edifício"),
            new Rule("DELETE", "/build/{orderId}", "Cancelou uma construção"),
            new Rule("POST", "/recruit", "Recrutou tropas"),
            new Rule("DELETE", "/recruit/{orderId}", "Cancelou um recrutamento"),
            new Rule("POST", "/mass-recruit", "Fez um recrutamento em massa"),
            new Rule("POST", "/research", "Começou uma pesquisa"),
            new Rule("DELETE", "/research/{orderId}", "Cancelou uma pesquisa"),
            new Rule("POST", "/commands", "Enviou tropas"),
            new Rule("POST", "/commands/{commandId}/cancel", "Cancelou um comando"),
            new Rule("POST", "/supports/{supportId}/return", "Mandou um apoio de volta"),
            new Rule("POST", "/farm/send", "Enviou um saque"),
            new Rule("POST", "/market/transports", "Enviou recursos pelo mercado"),
            new Rule("POST", "/market/offers", "Criou uma oferta no mercado"),
            new Rule("DELETE", "/market/offers/{offerId}", "Cancelou uma oferta no mercado"),
            new Rule("POST", "/market/offers/{offerId}/accept", "Aceitou uma oferta no mercado"),
            new Rule("POST", "/market/balance", "Equilibrou recursos entre as aldeias"),
            new Rule("POST", "/court/mint", "Cunhou moedas de ouro"),
            new Rule("PATCH", "/villages/{villageId}", "Renomeou uma aldeia"),
            new Rule("POST", "/messages", "Enviou uma mensagem"),
            new Rule("POST", "/replies", "Respondeu uma mensagem"),
            new Rule("POST", "/tribe-chat", "Escreveu no chat da tribo"),
            new Rule("POST", "/posts", "Escreveu no fórum da tribo"),
            new Rule("POST", "/forum", "Abriu um tópico no fórum da tribo"),
            new Rule("POST", "/donations", "Doou recursos à tribo"),
            new Rule("POST", "/hero/equip", "Trocou os itens do herói"),
            new Rule("POST", "/claim", "Resgatou uma recompensa"),
            new Rule("POST", "/start", "Começou uma expedição"),
            new Rule("POST", "/expeditions/collect", "Recolheu uma expedição"),
            new Rule("POST", "/support-request", "Pediu apoio à tribo")
    );

    /**
     * @param method  HTTP method
     * @param pattern the matched route pattern, e.g. {@code /api/v1/game/villages/{villageId}/build}
     * @return the line to show, or null when nothing worth showing changed
     */
    public static String describe(String method, String pattern) {
        if (pattern == null) {
            return "Outra ação na conta";
        }
        for (Rule rule : RULES) {
            if (rule.method().equalsIgnoreCase(method) && pattern.endsWith(rule.suffix())) {
                return rule.label();
            }
        }
        return "Outra ação na conta";
    }
}
