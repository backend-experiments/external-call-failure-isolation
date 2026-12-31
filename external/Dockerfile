FROM golang:1.27.5-alpine AS build
WORKDIR /src
COPY go.mod main.go ./
RUN CGO_ENABLED=0 go build -o /external .

FROM alpine:3.25.1
COPY --from=build /external /external
ENTRYPOINT ["/external"]
