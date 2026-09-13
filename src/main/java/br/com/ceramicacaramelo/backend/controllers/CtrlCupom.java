package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Cupom;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/cupons")
public class CtrlCupom {

    @Autowired
    private IFacade fachada;

    @GetMapping("/validar/{codigo}")
    public ResponseEntity<?> validar(@PathVariable String codigo) {
        Cupom filtro = new Cupom();
        filtro.setCodigo(codigo);
        List<?> resultados = fachada.consultar(filtro);
        if (resultados != null && !resultados.isEmpty()) {
            Cupom cupom = (Cupom) resultados.get(0);
            if (cupom.getAtivo()) {
                return ResponseEntity.ok(cupom);
            }
            return ResponseEntity.badRequest().body("Este cupom já foi utilizado ou está inativo.");
        }
        return ResponseEntity.badRequest().body("Cupom não encontrado.");
    }
}
