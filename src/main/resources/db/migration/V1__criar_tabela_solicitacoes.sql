CREATE TABLE solicitacoes (
    id                   BIGSERIAL     PRIMARY KEY,
    discente             VARCHAR(150)  NOT NULL,
    assunto              VARCHAR(150)  NOT NULL,
    descricao            VARCHAR(2000),
    semestre             VARCHAR(6)    NOT NULL,
    status               VARCHAR(20)   NOT NULL,
    posicao_lista_espera INTEGER,
    observacao           VARCHAR(500),
    avaliado_por         VARCHAR(150),
    criada_em            TIMESTAMP     NOT NULL,
    atualizada_em        TIMESTAMP     NOT NULL
);

CREATE INDEX idx_solicitacoes_semestre_status ON solicitacoes (semestre, status);
CREATE INDEX idx_solicitacoes_discente ON solicitacoes (discente);
