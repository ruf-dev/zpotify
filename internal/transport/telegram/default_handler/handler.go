package default_handler

import (
	tgapi "github.com/Red-Sock/go_tg/interfaces"
	"github.com/Red-Sock/go_tg/model"
	"github.com/Red-Sock/go_tg/model/response"
	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/localization"
	"go.zpotify.ru/zpotify/internal/transport/telegram/add"
)

type Handler struct {
	responseBuilder *localization.ResponseBuilder

	addHandler *add.Handler
}

func New(responseBuilder *localization.ResponseBuilder, addHandler *add.Handler) *Handler {
	return &Handler{
		responseBuilder: responseBuilder,
		addHandler:      addHandler,
	}
}

func (h *Handler) Handle(in *model.MessageIn, out tgapi.Chat) error {
	if in.Audio != nil && in.Chat.ID == in.From.ID {
		err := h.addHandler.Handle(in, out)
		if err != nil {
			return rerrors.Wrap(err)
		}
		return nil
	}

	msgOut := &response.MessageOut{
		Text: h.responseBuilder.GetResponses(in.Ctx).Hello(),
	}

	err := out.SendMessage(msgOut)
	if err != nil {
		return rerrors.Wrap(err)
	}
	return nil
}
