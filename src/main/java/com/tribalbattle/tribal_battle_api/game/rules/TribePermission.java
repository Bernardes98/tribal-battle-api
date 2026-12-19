package com.tribalbattle.tribal_battle_api.game.rules;

/** What a tribe cargo lets a member do. The founder and the leaders can do all of it. */
public enum TribePermission {
    DESCRIPTION("Editar a descrição e o brasão", "editar a descrição e o brasão da tribo"),
    RECRUIT("Convites e candidaturas", "convidar jogadores e responder candidaturas"),
    DIPLOMACY("Diplomacia", "mudar a diplomacia"),
    FORUM("Moderar o fórum", "apagar tópicos do fórum"),
    TREASURY("Usar o tesouro", "subir habilidades com o tesouro"),
    CIRCULAR("Enviar circulares", "enviar circulares"),
    SUPPORT("Fechar pedidos de apoio", "fechar pedidos de apoio de outros membros"),
    POLLS("Abrir enquetes", "abrir e encerrar enquetes");

    private final String label;
    private final String action;

    TribePermission(String label, String action) {
        this.label = label;
        this.action = action;
    }

    public String label() {
        return label;
    }

    /** Lower-case phrase for error messages: "Seu cargo não permite " + action. */
    public String action() {
        return action;
    }
}
