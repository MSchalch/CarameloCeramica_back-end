package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "logs_transacao")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LogTransacao extends EntidadeDominio {

    @Column(name = "data_hora", nullable = false)
    private LocalDateTime dataHora = LocalDateTime.now();

    @Column(nullable = false)
    private String usuario;

    @Column(nullable = false, length = 50)
    private String operacao;

    @Column(nullable = false, length = 100)
    private String entidade;

    @Column(columnDefinition = "TEXT")
    private String detalhes;
}
