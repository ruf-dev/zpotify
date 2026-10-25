package file_api_impl

import (
	"context"

	"go.redsock.ru/rerrors"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
)

func (impl *Impl) SearchImageFiles(ctx context.Context,
	req *zpotify_api.SearchImageFiles_Request) (
	*zpotify_api.SearchImageFiles_Response, error) {
	searchReq := domain.SearchImageFiles{
		Query:  req.Query,
		Scope:  toDomainImageFileScope(req.Scope),
		Limit:  uint64(req.Limit),
		Offset: uint64(req.Offset),
	}

	files, total, err := impl.fileService.SearchImageFiles(ctx, searchReq)
	if err != nil {
		return nil, rerrors.Wrap(err, "error searching image files")
	}

	return &zpotify_api.SearchImageFiles_Response{
		Files: toProtoImageFiles(files),
		Total: uint32(total),
	}, nil
}

func toDomainImageFileScope(scope zpotify_api.ImageFileScope) domain.ImageFileScope {
	switch scope {
	case zpotify_api.ImageFileScope_PENDING:
		return domain.ImageFileScopePending
	case zpotify_api.ImageFileScope_INSTALLED:
		return domain.ImageFileScopeInstalled
	default:
		return domain.ImageFileScopeAll
	}
}

func toProtoImageFiles(files []domain.ImageFile) []*zpotify_api.ImageFile {
	res := make([]*zpotify_api.ImageFile, 0, len(files))
	for _, f := range files {
		res = append(res, &zpotify_api.ImageFile{
			Id:        f.Id,
			Path:      f.Path,
			SizeBytes: f.SizeBytes,
			IsPending: f.IsPending,
		})
	}

	return res
}
