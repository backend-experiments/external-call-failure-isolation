// 가짜 외부 실행 서버. 지연과 오류를 넣고, 실제로 받은 호출과 만든 컨테이너를 집계한다.
package main

import (
	"encoding/json"
	"fmt"
	"math/rand"
	"net/http"
	"sync"
	"time"
)

const (
	normalDelay = 50 * time.Millisecond
	slowDelay   = 2 * time.Second
	flakyCycle  = 2 * time.Second
	flakyDown   = 400 * time.Millisecond
	lateRatio   = 0.4
)

type container struct {
	id, requestID string
	createdAt     time.Time
}

type server struct {
	mu         sync.Mutex
	mode       string
	modeSince  time.Time
	calls      map[string]int // 상황별로 받은 호출 수
	modeAt     map[string]int64
	containers map[string]container
	byKey      map[string]string
	created    int
	random     *rand.Rand
}

func main() {
	s := &server{mode: "normal", modeSince: time.Now(), calls: map[string]int{}, modeAt: map[string]int64{},
		containers: map[string]container{}, byKey: map[string]string{}, random: rand.New(rand.NewSource(1))}
	http.HandleFunc("POST /containers", s.create)
	http.HandleFunc("GET /containers", s.list)
	http.HandleFunc("DELETE /containers/{id}", s.remove)
	http.HandleFunc("POST /mode/{mode}", s.setMode)
	http.HandleFunc("GET /stats", s.stats)
	panic(http.ListenAndServe(":9090", nil))
}

func (s *server) create(w http.ResponseWriter, r *http.Request) {
	s.mu.Lock()
	mode, since := s.mode, s.modeSince
	s.calls[mode]++
	late := mode == "late" && s.random.Float64() < lateRatio
	s.mu.Unlock()

	switch {
	case mode == "stopped":
		for s.current() == "stopped" {
			if !wait(r, 20*time.Millisecond) {
				return
			}
		}
	case mode == "flaky" && time.Since(since)%flakyCycle < flakyDown:
		http.Error(w, "temporarily unavailable", http.StatusServiceUnavailable)
		return
	case mode == "slow":
		// 만들기 전에 느리다. 호출자가 먼저 끊으면 만들지 않는다.
		if !wait(r, slowDelay) {
			return
		}
	case late:
		// 만든 뒤 응답만 늦다. 호출자가 끊어도 컨테이너는 남는다.
		id := s.save(r)
		if wait(r, slowDelay) {
			fmt.Fprint(w, id)
		}
		return
	default:
		if !wait(r, normalDelay) {
			return
		}
	}
	fmt.Fprint(w, s.save(r))
}

// save 는 멱등 키가 같으면 새로 만들지 않고 처음 만든 컨테이너를 돌려준다.
func (s *server) save(r *http.Request) string {
	s.mu.Lock()
	defer s.mu.Unlock()
	key := r.Header.Get("Idempotency-Key")
	if id, ok := s.byKey[key]; ok && key != "" {
		return id
	}
	s.created++
	c := container{id: fmt.Sprintf("c-%d", s.created), requestID: r.Header.Get("X-Request-Id"), createdAt: time.Now()}
	s.containers[c.id] = c
	if key != "" {
		s.byKey[key] = c.id
	}
	return c.id
}

func (s *server) list(w http.ResponseWriter, _ *http.Request) {
	s.mu.Lock()
	defer s.mu.Unlock()
	for _, c := range s.containers {
		fmt.Fprintf(w, "%s %d\n", c.id, time.Since(c.createdAt).Milliseconds())
	}
}

func (s *server) remove(_ http.ResponseWriter, r *http.Request) {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.containers, r.PathValue("id"))
}

func (s *server) setMode(_ http.ResponseWriter, r *http.Request) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.mode, s.modeSince = r.PathValue("mode"), time.Now()
	s.modeAt[s.mode] = s.modeSince.UnixMilli()
}

func (s *server) stats(w http.ResponseWriter, _ *http.Request) {
	s.mu.Lock()
	defer s.mu.Unlock()
	byContainer := map[string]string{}
	for _, c := range s.containers {
		byContainer[c.id] = c.requestID
	}
	json.NewEncoder(w).Encode(map[string]any{
		"calls": s.calls, "modeAt": s.modeAt, "created": s.created, "containers": byContainer})
}

func (s *server) current() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.mode
}

// wait 는 끝까지 기다렸으면 true, 호출자가 먼저 끊었으면 false.
func wait(r *http.Request, d time.Duration) bool {
	select {
	case <-time.After(d):
		return true
	case <-r.Context().Done():
		return false
	}
}
