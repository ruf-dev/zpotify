package tests

import (
	"bytes"
	"context"
	"crypto/rand"
	"image"
	"image/color"
	"image/png"
	"io"
	"mime/multipart"
	"net/http"
	"strconv"
	"strings"
	"testing"

	"github.com/google/uuid"
	"github.com/stretchr/testify/require"
	"github.com/stretchr/testify/suite"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
)

const (
	searchImagesPath = "/api/file_meta/search_images"
	imageSide        = 8
)

type FileMetaSearchTestSuite struct {
	suite.Suite

	env *TestEnv

	userId int64
	user   apiClient

	otherUserId int64
	other       apiClient
}

func (s *FileMetaSearchTestSuite) SetupSuite() {
	s.env = NewTestEnv(s.T())

	var token string
	s.userId, token = s.env.CreateRegularUser(s.T())
	s.user = newApiClient(s.env.BaseUrl, token)

	s.otherUserId, token = s.env.CreateRegularUser(s.T())
	s.other = newApiClient(s.env.BaseUrl, token)
}

func (s *FileMetaSearchTestSuite) Test_SearchImageFiles_FindsByFolderAndReturnsFullPath() {
	t := s.T()
	album := "Album-" + uuid.NewString()

	inFolderId := s.user.uploadFileInFolder(t, album, "1.png", newPngFixture(t))
	s.user.uploadFileInFolder(t, "", "1-"+uuid.NewString()+".png", newPngFixture(t))

	response := s.search(s.user, newSearchImageFilesRequest(album, zpotify_api.ImageFileScope_IMAGE_FILE_SCOPE_UNSPECIFIED, 0, 0))

	require.Len(t, response.GetFiles(), 1)
	found := response.GetFiles()[0]
	require.Equal(t, inFolderId, found.GetId())
	require.Equal(t, "tmp/"+strconv.FormatInt(s.userId, 10)+"/"+album+"/1.png", found.GetPath())
	require.True(t, found.GetIsPending())
	require.EqualValues(t, 1, response.GetTotal())
}

func (s *FileMetaSearchTestSuite) Test_SearchImageFiles_ScopesReturnDifferentSets() {
	t := s.T()
	token := uuid.NewString()

	pendingId := s.user.uploadFileInFolder(t, "Pending-"+token, "cover.png", newPngFixture(t))
	installedId := s.insertInstalledFile(t, s.otherUserId, "library/"+token+"/cover.png")

	all := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_IMAGE_FILE_SCOPE_UNSPECIFIED, 0, 0))
	require.ElementsMatch(t, []int64{pendingId, installedId}, imageIdsOf(all))

	pending := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_PENDING, 0, 0))
	require.Equal(t, []int64{pendingId}, imageIdsOf(pending))

	installed := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_INSTALLED, 0, 0))
	require.Equal(t, []int64{installedId}, imageIdsOf(installed))
	require.False(t, installed.GetFiles()[0].GetIsPending())
}

func (s *FileMetaSearchTestSuite) Test_SearchImageFiles_SkipsNonImages() {
	t := s.T()
	token := uuid.NewString()

	imageId := s.insertInstalledFile(t, s.userId, "library/"+token+"/cover.JPG")
	s.insertInstalledFile(t, s.userId, "library/"+token+"/track.mp3")
	s.insertInstalledFile(t, s.userId, "library/"+token+"/notes.txt")

	response := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_INSTALLED, 0, 0))

	require.Equal(t, []int64{imageId}, imageIdsOf(response))
}

func (s *FileMetaSearchTestSuite) Test_SearchImageFiles_PagesAndCountsTotal() {
	t := s.T()
	token := uuid.NewString()

	ids := make([]int64, 0, 3)
	for _, name := range []string{"a.png", "b.png", "c.png"} {
		ids = append(ids, s.insertInstalledFile(t, s.userId, "library/"+token+"/"+name))
	}

	first := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_INSTALLED, 2, 0))
	require.Equal(t, ids[:2], imageIdsOf(first))
	require.EqualValues(t, 3, first.GetTotal())

	second := s.search(s.user, newSearchImageFilesRequest(token, zpotify_api.ImageFileScope_INSTALLED, 2, 2))
	require.Equal(t, ids[2:], imageIdsOf(second))
	require.EqualValues(t, 3, second.GetTotal())
}

func (s *FileMetaSearchTestSuite) Test_SearchImageFiles_HidesOtherUsersPendingFiles() {
	t := s.T()
	album := "Private-" + uuid.NewString()

	s.other.uploadFileInFolder(t, album, "1.png", newPngFixture(t))

	response := s.search(s.user, newSearchImageFilesRequest(album, zpotify_api.ImageFileScope_IMAGE_FILE_SCOPE_UNSPECIFIED, 0, 0))

	require.Empty(t, response.GetFiles())
	require.EqualValues(t, 0, response.GetTotal())
}

func (s *FileMetaSearchTestSuite) search(client apiClient, request *zpotify_api.SearchImageFiles_Request) *zpotify_api.SearchImageFiles_Response {
	response := &zpotify_api.SearchImageFiles_Response{}
	client.mustPost(s.T(), searchImagesPath, request, response)

	return response
}

func (s *FileMetaSearchTestSuite) insertInstalledFile(t *testing.T, ownerId int64, filePath string) int64 {
	t.Helper()

	var id int64
	err := s.env.Db.QueryRowContext(context.Background(),
		`INSERT INTO files_meta (file_path, duration_sec, added_by_id, size_bytes, verified)
		 VALUES ($1, 0, $2, 1, TRUE) RETURNING id`,
		filePath, ownerId,
	).Scan(&id)
	require.NoError(t, err)

	return id
}

func (c apiClient) uploadFileInFolder(t *testing.T, folder, fileName string, content []byte) int64 {
	t.Helper()

	var form bytes.Buffer
	writer := multipart.NewWriter(&form)

	err := writer.WriteField("folder", folder)
	require.NoError(t, err)

	part, err := writer.CreateFormFile("file", fileName)
	require.NoError(t, err)

	_, err = part.Write(content)
	require.NoError(t, err)

	err = writer.Close()
	require.NoError(t, err)

	httpRequest, err := http.NewRequestWithContext(
		context.Background(), http.MethodPost, c.baseUrl+"/wapi/files/upload", &form,
	)
	require.NoError(t, err)
	httpRequest.Header.Set("Authorization", c.token)
	httpRequest.Header.Set("Content-Type", writer.FormDataContentType())

	httpResponse, err := http.DefaultClient.Do(httpRequest)
	require.NoError(t, err)
	defer closeBody(t, httpResponse)

	body, err := io.ReadAll(httpResponse.Body)
	require.NoError(t, err)
	require.Equal(t, http.StatusOK, httpResponse.StatusCode, string(body))

	idText := strings.TrimSuffix(strings.TrimPrefix(strings.TrimSpace(string(body)), `{"id": `), "}")
	fileId, err := strconv.ParseInt(idText, 10, 64)
	require.NoError(t, err, string(body))

	return fileId
}

func newSearchImageFilesRequest(query string, scope zpotify_api.ImageFileScope, limit, offset uint32) *zpotify_api.SearchImageFiles_Request {
	return &zpotify_api.SearchImageFiles_Request{
		Query:  query,
		Scope:  scope,
		Limit:  limit,
		Offset: offset,
	}
}

func newPngFixture(t *testing.T) []byte {
	t.Helper()

	nonce := make([]byte, 3)
	_, err := rand.Read(nonce)
	require.NoError(t, err)

	canvas := image.NewRGBA(image.Rect(0, 0, imageSide, imageSide))
	fill := color.RGBA{R: nonce[0], G: nonce[1], B: nonce[2], A: 255}
	for x := 0; x < imageSide; x++ {
		for y := 0; y < imageSide; y++ {
			canvas.Set(x, y, fill)
		}
	}

	var encoded bytes.Buffer
	err = png.Encode(&encoded, canvas)
	require.NoError(t, err)

	return encoded.Bytes()
}

func imageIdsOf(response *zpotify_api.SearchImageFiles_Response) []int64 {
	ids := make([]int64, 0, len(response.GetFiles()))
	for _, file := range response.GetFiles() {
		ids = append(ids, file.GetId())
	}

	return ids
}

func Test_FileMetaSearch(t *testing.T) {
	suite.Run(t, new(FileMetaSearchTestSuite))
}
