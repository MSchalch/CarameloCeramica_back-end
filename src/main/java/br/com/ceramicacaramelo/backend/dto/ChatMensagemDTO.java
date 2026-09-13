package br.com.ceramicacaramelo.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ChatMensagemDTO {
    private String remetente; // "usuario" ou "bot"
    private String texto;
}
