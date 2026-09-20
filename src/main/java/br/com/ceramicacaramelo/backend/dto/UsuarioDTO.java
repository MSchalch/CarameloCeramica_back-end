package br.com.ceramicacaramelo.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UsuarioDTO {
    private Long id;
    private String nome;
    private String login;
    private String perfil;
    private Boolean ativo;
    private Long clienteId;
    private LocalDateTime dataCadastro;
}
