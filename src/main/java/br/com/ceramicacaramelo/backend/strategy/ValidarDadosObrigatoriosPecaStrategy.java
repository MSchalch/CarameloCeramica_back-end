package br.com.ceramicacaramelo.backend.strategy;

import br.com.ceramicacaramelo.backend.domain.EntidadeDominio;
import br.com.ceramicacaramelo.backend.domain.Peca;

public class ValidarDadosObrigatoriosPecaStrategy implements IStrategy {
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
        }
        return null;
    }
}
