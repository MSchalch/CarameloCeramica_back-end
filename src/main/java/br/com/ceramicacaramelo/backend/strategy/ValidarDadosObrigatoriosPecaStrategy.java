package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;
import jakarta.persistence.EntityManager;

public class ValidarDadosObrigatoriosPecaStrategy implements IStrategy {

    private final EntityManager entityManager;

    public ValidarDadosObrigatoriosPecaStrategy() {
        this.entityManager = null;
    }

    public ValidarDadosObrigatoriosPecaStrategy(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public String processar(EntidadeDominio entidade) {
        if (entidade instanceof Peca peca) {
            if (peca.getNome() == null || peca.getNome().trim().isEmpty()) {
                return "O nome da peça é obrigatório.";
            }
            if (peca.getArtesaoMarca() == null || peca.getArtesaoMarca().trim().isEmpty()) {
                return "O artesão ou marca da peça é obrigatório.";
            }
            if (peca.getCategoria() == null || peca.getCategoria().trim().isEmpty()) {
                return "A categoria da peça é obrigatória.";
            }
            if (peca.getTipoArgila() == null || peca.getTipoArgila().trim().isEmpty()) {
                return "O tipo de argila é obrigatório.";
            }
            if (peca.getTipoEsmalte() == null || peca.getTipoEsmalte().trim().isEmpty()) {
                return "O tipo de esmalte é obrigatório.";
            }
            if (peca.getAltura() == null || peca.getAltura().doubleValue() <= 0) {
                return "A altura da peça deve ser maior que zero.";
            }
            if (peca.getDiametro() == null || peca.getDiametro().doubleValue() <= 0) {
                return "O diâmetro da peça deve ser maior que zero.";
            }
            if (peca.getPeso() == null || peca.getPeso().doubleValue() <= 0) {
                return "O peso da peça deve ser maior que zero.";
            }
            if (peca.getVolume() == null || peca.getVolume().doubleValue() <= 0) {
                return "O volume da peça deve ser maior que zero.";
            }
            if (peca.getGrupoPrecificacao() == null || peca.getGrupoPrecificacao().trim().isEmpty()) {
                return "O grupo de precificação é obrigatório.";
            }
            // RN0062: Toda peça deve ter um custo associado
            if (peca.getCusto() == null || peca.getCusto().doubleValue() <= 0) {
                return "Regra RN0062: Toda peça deve ter um valor de custo maior que zero associado.";
            }

            // RF0051, RN0050, RN0061, RN0064: Validação de Entrada em Estoque
            if (peca.getQuantidadeEntrada() != null) {
                if (peca.getQuantidadeEntrada() <= 0) {
                    return "Regra RN0061: Não é permitida entrada de estoque com quantidade zero ou negativa.";
                }
                if (peca.getFornecedorEntrada() == null || peca.getFornecedorEntrada().trim().isEmpty()) {
                    return "Regra RN0050: O fornecedor ou estúdio é obrigatório na entrada de estoque.";
                }
                if (peca.getDataEntrada() == null) {
                    return "Regra RN0064: Não é permitida entrada de itens em estoque sem data registrada.";
                }
            }

            // RN0015 (Inativação manual) e RN0017 (Ativação manual)
            if (peca.getId() != null && entityManager != null) {
                Peca pecaBanco = entityManager.find(Peca.class, peca.getId());
                if (pecaBanco != null) {
                    boolean estavaAtiva = Boolean.TRUE.equals(pecaBanco.getAtivo());
                    boolean vaiFicarAtiva = peca.getAtivo() == null || Boolean.TRUE.equals(peca.getAtivo());

                    // RN0015: Inativação manual exige justificativa e categoria de inativação
                    if (estavaAtiva && !vaiFicarAtiva && (peca.getEstoque() == null || peca.getEstoque() > 0)) {
                        if (peca.getMotivoInativacao() == null || peca.getMotivoInativacao().trim().isEmpty()) {
                            return "Regra RN0015: A inativação manual exige uma justificativa.";
                        }
                        if (peca.getCategoriaInativacao() == null || peca.getCategoriaInativacao().trim().isEmpty()) {
                            return "Regra RN0015: A inativação manual exige uma categoria de inativação.";
                        }
                    }

                    // RN0017: Toda ativação exige justificativa e categoria de ativação (exceto reativação por entrada de estoque)
                    if (!estavaAtiva && vaiFicarAtiva && peca.getQuantidadeEntrada() == null) {
                        if (peca.getMotivoAtivacao() == null || peca.getMotivoAtivacao().trim().isEmpty()) {
                            return "Regra RN0017: A ativação da peça exige uma justificativa.";
                        }
                        if (peca.getCategoriaAtivacao() == null || peca.getCategoriaAtivacao().trim().isEmpty()) {
                            return "Regra RN0017: A ativação da peça exige uma categoria de ativação.";
                        }
                    }
                }
            }
        }
        return null;
    }
}
