CREATE TABLE pecas (
    id BIGSERIAL PRIMARY KEY,
    data_cadastro TIMESTAMP NOT NULL,
    sku VARCHAR(100) NOT NULL UNIQUE,
    nome VARCHAR(255) NOT NULL,
    artesao_marca VARCHAR(255) NOT NULL,
    categoria VARCHAR(100) NOT NULL,
    tipo_argila VARCHAR(100) NOT NULL,
    tipo_esmalte VARCHAR(100) NOT NULL,
    altura NUMERIC(10, 2) NOT NULL,
    diametro NUMERIC(10, 2) NOT NULL,
    peso NUMERIC(10, 2) NOT NULL,
    volume NUMERIC(10, 2) NOT NULL,
    vai_ao_forno BOOLEAN NOT NULL DEFAULT TRUE,
    vai_ao_microondas BOOLEAN NOT NULL DEFAULT TRUE,
    grupo_precificacao VARCHAR(100) NOT NULL,
    custo NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    margem_lucro NUMERIC(5, 2) NOT NULL DEFAULT 30.00,
    valor_venda NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    estoque INTEGER NOT NULL DEFAULT 0,
    imagem_url TEXT,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    motivo_inativacao TEXT,
    categoria_inativacao VARCHAR(100),
    motivo_ativacao TEXT,
    categoria_ativacao VARCHAR(100)
);

CREATE TABLE peca_categorias (
    peca_id BIGINT NOT NULL,
    categoria VARCHAR(100) NOT NULL,
    CONSTRAINT fk_peca_categorias_peca FOREIGN KEY (peca_id) REFERENCES pecas(id) ON DELETE CASCADE
);
