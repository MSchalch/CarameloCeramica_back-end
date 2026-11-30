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
public class ChatRequisicaoDTO {
    private String mensagem;
    private Long clienteId;
    private String nomeUsuario;
    private List<ChatMensagemDTO> historico = new ArrayList<>();
}