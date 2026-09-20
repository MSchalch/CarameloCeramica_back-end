package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "usuarios")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Usuario extends EntidadeDominio {

    @Column(nullable = false)
    private String nome;

    @Column(unique = true, nullable = false)
    private String login;

    @Column(nullable = false)
    private String senha;

    @Column(nullable = false, length = 50)
    private String perfil; // "ADMIN" ou "CLIENTE"

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "cliente_id")
    private Long clienteId;
}
