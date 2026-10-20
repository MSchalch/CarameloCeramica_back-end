package br.com.ceramicacaramelo.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatRespostaDTO {
    private String resposta;
    private List<PecaRecomendadaDTO> itensRecomendados = new ArrayList<>();
    private String categoriaFoco;
    private String versaoModelo;
    private String explicacaoPersonalizacao;
    private List<String> conteudosSugeridos = new ArrayList<>();

    public ChatRespostaDTO(String resposta, List<PecaRecomendadaDTO> itensRecomendados) {
        this.resposta = resposta;
        this.itensRecomendados = itensRecomendados != null ? itensRecomendados : new ArrayList<>();
    }
}
